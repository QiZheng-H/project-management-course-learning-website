package com.spm.preview.service;

import com.spm.preview.config.PreviewProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 预览缓存/工作目录的路径安全、原子发布、旧版本清理、删除清理与启动孤儿清理单元测试。
 */
class PreviewCacheTest {

    private static final String KEY_A = "a".repeat(64);
    private static final String KEY_B = "b".repeat(64);

    @TempDir
    Path tempDir;

    private PreviewProperties properties;
    private PreviewCache cache;

    @BeforeEach
    void setUp() {
        properties = new PreviewProperties();
        properties.setCacheRoot(tempDir.resolve("cache").toString());
        properties.setWorkRoot(tempDir.resolve("work").toString());
        cache = new PreviewCache(properties);
    }

    @Test
    void cacheKeysAndResourcePathsMustStayInsideConfiguredRoots() {
        assertThat(cache.cacheFile(7, KEY_A)).isEqualTo(cache.cacheRoot().resolve("7").resolve(KEY_A + ".pdf"));
        assertThat(cache.resourceCacheDirectory(7).normalize().startsWith(cache.cacheRoot())).isTrue();
        assertThat(cache.cacheFile(7, KEY_A).normalize().startsWith(cache.cacheRoot())).isTrue();

        assertThatThrownBy(() -> cache.cacheFile(7, "../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.cacheFile(7, "A".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.cacheFile(7, "a".repeat(63))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.cacheFile(0, KEY_A)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.cacheFile(-5, KEY_A)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.resourceCacheDirectory(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsIdenticalCacheAndWorkRoots() {
        PreviewProperties broken = new PreviewProperties();
        broken.setCacheRoot(tempDir.resolve("same").toString());
        broken.setWorkRoot(tempDir.resolve("same").toString());

        assertThatThrownBy(() -> new PreviewCache(broken)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void publishMakesValidatedPdfReadyAndEvictsOtherVersionsAndTemps() throws Exception {
        Path validatedA = tempDir.resolve("validated-a.pdf");
        Files.writeString(validatedA, "pdf-a", StandardCharsets.ISO_8859_1);
        Path validatedB = tempDir.resolve("validated-b.pdf");
        Files.writeString(validatedB, "pdf-b", StandardCharsets.ISO_8859_1);

        assertThat(cache.isReady(42, KEY_A)).isFalse();
        Path targetA = cache.publish(42, KEY_A, validatedA);
        assertThat(targetA).isEqualTo(cache.cacheFile(42, KEY_A));
        assertThat(cache.isReady(42, KEY_A)).isTrue();
        assertThat(Files.readString(targetA, StandardCharsets.ISO_8859_1)).isEqualTo("pdf-a");

        // 同资源发布新版本：旧版本文件与临时文件被清理。
        Path staleTemp = cache.resourceCacheDirectory(42).resolve(KEY_B + ".pdf.tmp-leftover");
        Files.writeString(staleTemp, "temp");
        Path targetB = cache.publish(42, KEY_B, validatedB);
        assertThat(cache.isReady(42, KEY_B)).isTrue();
        assertThat(cache.isReady(42, KEY_A)).isFalse();
        assertThat(targetA).doesNotExist();
        assertThat(staleTemp).doesNotExist();
        try (var files = Files.list(cache.resourceCacheDirectory(42))) {
            assertThat(files.map(path -> path.getFileName().toString()).toList()).containsExactly(KEY_B + ".pdf");
        }
        assertThat(targetB).exists();
    }

    @Test
    void isReadyRejectsMissingEmptyOversizedAndNonRegularEntries() throws Exception {
        Path target = cache.cacheFile(9, KEY_A);
        Files.createDirectories(target.getParent());
        Files.write(target, new byte[0]);
        assertThat(cache.isReady(9, KEY_A)).isFalse();

        Files.writeString(target, "x", StandardCharsets.ISO_8859_1);
        assertThat(cache.isReady(9, KEY_A)).isTrue();

        properties.setMaxPdfBytes(1);
        Files.writeString(target, "too-large-for-limit", StandardCharsets.ISO_8859_1);
        assertThat(cache.isReady(9, KEY_A)).isFalse();

        properties.setMaxPdfBytes(1024);
        Files.delete(target);
        Files.createDirectory(target);
        assertThat(cache.isReady(9, KEY_A)).isFalse();
    }

    @Test
    void evictResourceRemovesAllCachedVersionsAndIsIdempotent() throws Exception {
        Path validated = tempDir.resolve("validated.pdf");
        Files.writeString(validated, "pdf", StandardCharsets.ISO_8859_1);
        cache.publish(55, KEY_A, validated);
        cache.publish(56, KEY_A, validated);
        assertThat(cache.isReady(55, KEY_A)).isTrue();
        assertThat(cache.isReady(56, KEY_A)).isTrue();

        cache.evictResource(55);
        cache.evictResource(55);

        assertThat(cache.resourceCacheDirectory(55)).doesNotExist();
        assertThat(cache.isReady(55, KEY_A)).isFalse();
        assertThat(cache.isReady(56, KEY_A)).isTrue();
        cache.evictResource(0);
        cache.evictResource(-3);
        assertThat(cache.isReady(56, KEY_A)).isTrue();
    }

    @Test
    void attemptDirectoriesLiveUnderWorkRootAndOutsidePathsAreNeverDeleted() throws Exception {
        Path attempt = cache.createAttemptDirectory();
        assertThat(attempt).exists().startsWith(cache.workRoot());
        Path nested = attempt.resolve("in").resolve("document.docx");
        Files.createDirectories(nested.getParent());
        Files.writeString(nested, "source");
        Path log = attempt.resolve("logs").resolve("stdout.log");
        Files.createDirectories(log.getParent());
        Files.writeString(log, "log");

        cache.deleteAttemptTree(attempt);
        assertThat(attempt).doesNotExist();

        // 工作根目录之外的路径（包括工作根目录本身）不得被删除。
        Path outside = tempDir.resolve("outside-dir");
        Files.createDirectories(outside);
        Files.writeString(outside.resolve("keep.txt"), "keep");
        cache.deleteAttemptTree(outside);
        cache.deleteAttemptTree(cache.workRoot());
        cache.deleteAttemptTree(null);
        assertThat(outside.resolve("keep.txt")).exists();
        assertThat(cache.workRoot()).exists();
    }

    @Test
    void startupCleanupRemovesOrphanAttemptsAndTempFilesButKeepsPublishedPdfs() throws Exception {
        Path validated = tempDir.resolve("validated.pdf");
        Files.writeString(validated, "pdf", StandardCharsets.ISO_8859_1);
        cache.publish(77, KEY_A, validated);
        Path published = cache.cacheFile(77, KEY_A);

        // 模拟上次进程被强杀后留下的 attempt 目录与发布临时文件。
        Path orphanAttempt = propertiesPath(cache.workRoot()).resolve("attempt-orphan");
        Files.createDirectories(orphanAttempt.resolve("in"));
        Files.writeString(orphanAttempt.resolve("in").resolve("document.docx"), "orphan");
        Files.writeString(cache.workRoot().resolve("stray-file.txt"), "stray");
        Path tempFile = cache.resourceCacheDirectory(88).resolve(KEY_B + ".pdf.tmp-crashed");
        Files.createDirectories(tempFile.getParent());
        Files.writeString(tempFile, "partial");

        PreviewCache restarted = new PreviewCache(properties);

        assertThat(orphanAttempt).doesNotExist();
        assertThat(cache.workRoot().resolve("stray-file.txt")).doesNotExist();
        assertThat(tempFile).doesNotExist();
        assertThat(published).exists();
        assertThat(restarted.isReady(77, KEY_A)).isTrue();
        try (var entries = Files.list(restarted.workRoot())) {
            assertThat(entries.toList()).isEmpty();
        }
    }

    @Test
    void publishWritesCompleteFileOnlyOnceAndLeavesNoTempFiles() throws Exception {
        Path validated = tempDir.resolve("validated-final.pdf");
        byte[] content = PdfOutputValidatorTest.validPdf(2);
        Files.write(validated, content);

        Path target = cache.publish(101, KEY_A, validated);

        assertThat(Files.readAllBytes(target)).isEqualTo(content);
        try (var files = Files.list(target.getParent())) {
            List<String> names = files.map(path -> path.getFileName().toString()).toList();
            assertThat(names).containsExactly(KEY_A + ".pdf");
        }
    }

    private static Path propertiesPath(Path path) {
        return path;
    }
}
