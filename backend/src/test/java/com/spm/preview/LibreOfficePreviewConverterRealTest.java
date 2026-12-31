package com.spm.preview;

import com.spm.common.exception.BusinessException;
import com.spm.preview.config.PreviewProperties;
import com.spm.preview.converter.LibreOfficePreviewConverter;
import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import com.spm.preview.service.PdfOutputValidator;
import com.spm.preview.service.PreviewCache;
import com.spm.resource.service.ResourceFileStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实 LibreOffice 转换的可选验收测试，默认不执行（不进入普通 CI/单测）。
 *
 * <p>运行方式（在 backend 目录，设置 SPM_REAL_LIBREOFFICE_TEST=true，可用 SPM_SOFFICE 指定 soffice 路径）：</p>
 * <pre>
 *   $env:SPM_REAL_LIBREOFFICE_TEST = "true"
 *   $env:SPM_SOFFICE = "C:\...\soffice.com"
 *   .\mvnw.cmd -Dtest=LibreOfficePreviewConverterRealTest test
 * </pre>
 *
 * <p>覆盖：真实 docx/pptx 转换成功并通过 PDF 结构/页数校验；空文件、截断损坏、纯文本伪装、图片伪装 pptx
 * 在进入转换前被上传门禁拒绝；.doc/.ppt 默认不支持；真实超时能终止进程树并清理工作目录。</p>
 */
@EnabledIfEnvironmentVariable(named = "SPM_REAL_LIBREOFFICE_TEST", matches = "true")
class LibreOfficePreviewConverterRealTest {

    private static final Pattern PAGE_OBJECT = Pattern.compile("/Type\\s*/Page(?![a-zA-Z])");

    private static PreviewProperties properties;
    private static PreviewCache cache;
    private static LibreOfficePreviewConverter converter;
    private static PdfOutputValidator validator;
    private static ResourceFileStore fileStore;
    private static Path samples;
    private static Path resultDirectory;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void setUpAll() throws IOException {
        Path repoRoot = locateRepoRoot();
        samples = repoRoot.resolve("tools").resolve("preview-spike").resolve("samples");
        assertThat(samples).isDirectory();

        resultDirectory = repoRoot.resolve("backend").resolve("target").resolve("real-preview-test");
        deleteQuietly(resultDirectory);
        Files.createDirectories(resultDirectory);

        properties = new PreviewProperties();
        properties.setCacheRoot(resultDirectory.resolve("cache").toString());
        properties.setWorkRoot(resultDirectory.resolve("work").toString());
        properties.setMaxConcurrency(1);
        properties.setQueueCapacity(1);
        properties.setTimeout(Duration.ofSeconds(120));
        properties.setMaxAttempts(1);
        String soffice = System.getenv("SPM_SOFFICE");
        if (soffice != null && !soffice.isBlank()) {
            properties.setLibreOfficeExecutable(soffice);
        }
        cache = new PreviewCache(properties);
        converter = new LibreOfficePreviewConverter(properties);
        validator = new PdfOutputValidator();

        MockEnvironment environment = new MockEnvironment()
                .withProperty("SPM_STORAGE_ROOT", tempDir().resolve("storage").toString());
        fileStore = new ResourceFileStore(environment);
    }

    @Test
    void realLibreOfficeIsDetectedAndConvertsDocxAndPptxToValidatedPdf() throws Exception {
        assertThat(converter.isAvailable())
                .as("LibreOffice 可执行文件应可被发现（可用 SPM_SOFFICE / SPM_PREVIEW_LIBREOFFICE_EXECUTABLE 指定）")
                .isTrue();
        assertThat(converter.converterId()).startsWith("libreoffice-");

        verifyRealConversion("word/spm_course_comprehensive.docx", ".docx", "writer_pdf_Export");
        verifyRealConversion("slides/spm_course_deck.pptx", ".pptx", "impress_pdf_Export");
    }

    @Test
    void invalidAndMasqueradedSamplesAreRejectedBeforeConversion() throws Exception {
        List<String> failures = List.of(
                "failures/empty.docx",
                "failures/empty.pptx",
                "failures/corrupt_truncated.docx",
                "failures/image_as.pptx",
                "failures/plain_text_as.docx");
        for (String relative : failures) {
            Path sample = samples.resolve(relative);
            assertThat(sample).as("样例文件 " + relative).isRegularFile();
            String extension = relative.substring(relative.lastIndexOf('.'));
            assertThatThrownBy(() -> fileStore.validateContent(sample, extension))
                    .as("非法样例 " + relative + " 必须在上传/转换前被拒绝")
                    .isInstanceOf(BusinessException.class);
            System.out.println("[REAL-PREVIEW] rejected before conversion: " + relative
                    + " size=" + Files.size(sample));
        }

        // .doc/.ppt 不在白名单内，即使内容真实可解析也不得默认放行。
        assertThatThrownBy(() -> fileStore.requireSupportedExtension("spm_course_comprehensive.doc"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> fileStore.requireSupportedExtension("spm_course_deck.ppt"))
                .isInstanceOf(BusinessException.class);
        assertThat(fileStore.allowedExtensions()).containsExactlyInAnyOrder(".md", ".docx", ".pptx");
    }

    @Test
    void realTimeoutTerminatesProcessTreeAndReleasesAttemptDirectory() throws Exception {
        Path source = samples.resolve("word/spm_course_comprehensive.docx");
        Path attempt = cache.createAttemptDirectory();
        long startedAt = System.nanoTime();
        try {
            assertThatThrownBy(() -> converter.convert(source, ".docx", attempt, Duration.ofMillis(150)))
                    .isInstanceOf(PreviewConversionException.class)
                    .satisfies(error -> {
                        PreviewConversionException conversionException = (PreviewConversionException) error;
                        assertThat(conversionException.getCode()).isEqualTo(PreviewFailureCode.PREVIEW_TIMEOUT);
                        assertThat(conversionException.getDetail()).contains("超时");
                    });
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
            System.out.println("[REAL-PREVIEW] timeout observed after " + elapsedMillis + " ms");
            assertThat(elapsedMillis).isLessThan(30_000L);

            // 若 soffice 子进程仍占用 UserInstallation/输入文件，Windows 下删除会失败并留下目录。
            cache.deleteAttemptTree(attempt);
            assertThat(attempt).doesNotExist();
        } finally {
            cache.deleteAttemptTree(attempt);
        }
    }

    private void verifyRealConversion(String relativeSample, String extension, String expectedFilter) throws Exception {
        Path source = samples.resolve(relativeSample);
        assertThat(source).as("样例文件 " + relativeSample).isRegularFile();
        // 1) 与上传链路相同的源文件门禁。
        fileStore.validateContent(source, extension);

        // 2) 真实 LibreOffice 转换（独立 attempt / UserInstallation / 输出目录）。
        Path attempt = cache.createAttemptDirectory();
        long startedAt = System.nanoTime();
        try {
            Path pdf = converter.convert(source, extension, attempt, Duration.ofSeconds(120));
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
            assertThat(pdf).isRegularFile().startsWith(attempt);
            String stdout = Files.readString(attempt.resolve("logs").resolve("stdout.log"), StandardCharsets.UTF_8).trim();
            String stderr = Files.readString(attempt.resolve("logs").resolve("stderr.log"), StandardCharsets.UTF_8).trim();

            // 3) 与生产链路相同的转换后 PDF 校验。
            validator.validate(pdf, properties.getMaxPdfBytes(), properties.getMaxPdfPages());
            byte[] bytes = Files.readAllBytes(pdf);
            String content = new String(bytes, StandardCharsets.ISO_8859_1);
            Matcher matcher = PAGE_OBJECT.matcher(content);
            int pages = 0;
            while (matcher.find()) {
                pages++;
            }
            assertThat(pages).isGreaterThanOrEqualTo(1).isLessThanOrEqualTo(properties.getMaxPdfPages());
            assertThat(content).startsWith("%PDF-");

            // 4) 走真实缓存发布路径，缓存可读。
            String key = "a".repeat(64);
            Path cached = cache.publish(1001, key, pdf);
            assertThat(cache.isReady(1001, key)).isTrue();
            assertThat(Files.readAllBytes(cached)).isEqualTo(bytes);

            System.out.println("[REAL-PREVIEW] converted " + relativeSample + " -> pdf bytes=" + bytes.length
                    + " pages=" + pages + " elapsedMs=" + elapsedMillis
                    + " expectedFilter=" + expectedFilter + " stdout=[" + stdout + "] stderr=[" + stderr + "]");
        } finally {
            cache.deleteAttemptTree(attempt);
        }
        assertThat(attempt).doesNotExist();
    }

    private static Path locateRepoRoot() {
        Path current = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("backend").resolve("pom.xml"))
                    && Files.isDirectory(current.resolve("tools"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("无法定位仓库根目录（需包含 backend/pom.xml 与 tools/）");
    }

    private static Path tempDir() {
        try {
            return Files.createTempDirectory("spm-real-preview-storage-");
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void deleteQuietly(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var paths = Files.walk(root)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 由系统临时目录回收
                }
            });
        } catch (IOException ignored) {
            // 由系统临时目录回收
        }
    }
}
