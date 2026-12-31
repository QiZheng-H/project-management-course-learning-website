package com.spm.preview.service;

import com.spm.preview.config.PreviewProperties;
import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 预览产物缓存与临时工作目录管理。
 *
 * <ul>
 *   <li>缓存布局：{@code cacheRoot/{resourceId}/{cacheKey}.pdf}，cacheKey 为 64 位 SHA-256 十六进制，
 *       包含 resourceId、资源内容 sha256、扩展名与转换器版本；不使用原始文件名寻址。</li>
 *   <li>临时布局：{@code workRoot/attempt-{uuid}/}，每次转换尝试独占，结束即清理；启动时清理上次进程遗留。</li>
 *   <li>发布采用“先写同目录临时文件，再原子重命名”，避免并发读取到半成品；POSIX 文件系统上设置仅属主可读写。</li>
 *   <li>清理策略：资源删除时由预览服务调用 {@link #evictResource(long)} 删除该资源目录；
 *       新版本成功发布后清理同资源旧版本文件；缓存目录可随时人工删除，缺失时自动重新转换。</li>
 * </ul>
 */
@Component
public class PreviewCache {

    private static final Logger log = LoggerFactory.getLogger(PreviewCache.class);
    private static final Pattern CACHE_KEY_PATTERN = Pattern.compile("[0-9a-f]{64}");

    private final PreviewProperties properties;
    private final Path cacheRoot;
    private final Path workRoot;

    public PreviewCache(PreviewProperties properties) {
        this.properties = properties;
        Path base = resolveBaseDirectory(Paths.get(System.getProperty("user.dir", ".")));
        this.cacheRoot = resolveUnderBase(base, properties.getCacheRoot());
        this.workRoot = resolveUnderBase(base, properties.getWorkRoot());
        if (cacheRoot.equals(workRoot)) {
            throw new IllegalStateException("app.preview.cache-root 与 app.preview.work-root 不能是同一目录");
        }
        try {
            Files.createDirectories(cacheRoot);
            Files.createDirectories(workRoot);
            restrictPermissions(cacheRoot, true);
            restrictPermissions(workRoot, true);
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建预览缓存/工作目录: " + exception.getMessage(), exception);
        }
        cleanupOrphans();
    }

    public Path cacheRoot() {
        return cacheRoot;
    }

    public Path workRoot() {
        return workRoot;
    }

    public Path resourceCacheDirectory(long resourceId) {
        if (resourceId <= 0) {
            throw new IllegalArgumentException("resourceId 必须为正整数");
        }
        Path directory = cacheRoot.resolve(String.valueOf(resourceId)).normalize();
        if (!directory.startsWith(cacheRoot)) {
            throw new IllegalArgumentException("非法的预览缓存路径");
        }
        return directory;
    }

    public Path cacheFile(long resourceId, String cacheKey) {
        if (cacheKey == null || !CACHE_KEY_PATTERN.matcher(cacheKey).matches()) {
            throw new IllegalArgumentException("非法的预览缓存键");
        }
        Path file = resourceCacheDirectory(resourceId).resolve(cacheKey + ".pdf").normalize();
        if (!file.startsWith(cacheRoot)) {
            throw new IllegalArgumentException("非法的预览缓存路径");
        }
        return file;
    }

    /**
     * 缓存是否可读：常规文件（不跟随符号链接）、非空且不超过 PDF 大小上限。
     */
    public boolean isReady(long resourceId, String cacheKey) {
        try {
            Path file = cacheFile(resourceId, cacheKey);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            long size = Files.size(file);
            return size > 0 && size <= properties.getMaxPdfBytes();
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    /**
     * 将已通过 PdfOutputValidator 的 PDF 原子发布到缓存，并清理同资源的旧版本产物。
     */
    public Path publish(long resourceId, String cacheKey, Path validatedPdf) {
        Path target = cacheFile(resourceId, cacheKey);
        Path directory = target.getParent();
        Path temp = null;
        try {
            Files.createDirectories(directory);
            restrictPermissions(directory, true);
            temp = directory.resolve(cacheKey + ".pdf.tmp-" + UUID.randomUUID());
            Files.copy(validatedPdf, temp, StandardCopyOption.REPLACE_EXISTING);
            restrictPermissions(temp, false);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            restrictPermissions(target, false);
            evictOtherVersions(resourceId, cacheKey);
            return target;
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE,
                    "无法写入预览缓存目录: " + exception.getMessage(), exception);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 尽力清理临时文件
                }
            }
        }
    }

    /**
     * 为一次转换尝试创建独占目录，位于 workRoot 下。
     */
    public Path createAttemptDirectory() {
        try {
            Files.createDirectories(workRoot);
            Path directory = workRoot.resolve("attempt-" + UUID.randomUUID()).normalize();
            if (!directory.startsWith(workRoot)) {
                throw new IllegalStateException("尝试目录越出工作根目录");
            }
            Files.createDirectories(directory);
            restrictPermissions(directory, true);
            return directory;
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE,
                    "无法创建预览转换工作目录: " + exception.getMessage(), exception);
        }
    }

    public void deleteAttemptTree(Path attemptDirectory) {
        if (attemptDirectory == null) {
            return;
        }
        Path normalized = attemptDirectory.toAbsolutePath().normalize();
        if (!normalized.startsWith(workRoot) || normalized.equals(workRoot)) {
            log.warn("拒绝清理工作根目录之外的路径: {}", normalized);
            return;
        }
        deleteTree(normalized);
    }

    /**
     * 资源删除后清理其全部预览缓存。
     */
    public void evictResource(long resourceId) {
        if (resourceId <= 0) {
            return;
        }
        deleteTree(resourceCacheDirectory(resourceId));
    }

    /**
     * 新版本发布后删除同资源下其他版本与残留临时文件。
     */
    public void evictOtherVersions(long resourceId, String keepCacheKey) {
        Path directory = resourceCacheDirectory(resourceId);
        if (!Files.isDirectory(directory)) {
            return;
        }
        String keepName = keepCacheKey + ".pdf";
        try (Stream<Path> stream = Files.list(directory)) {
            List<Path> stale = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().equals(keepName))
                    .toList();
            for (Path path : stale) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    log.warn("清理旧预览缓存失败 {}: {}", path, exception.getMessage());
                }
            }
        } catch (IOException exception) {
            log.warn("扫描预览缓存目录失败 {}: {}", directory, exception.getMessage());
        }
    }

    /**
     * 启动清理：删除上次运行遗留的 attempt 目录与缓存目录内的临时发布文件。
     * 缓存 PDF 本身跨重启保留；workRoot 视为单实例独占目录。
     */
    private void cleanupOrphans() {
        int removedDirs = 0;
        try (Stream<Path> stream = Files.list(workRoot)) {
            List<Path> children = stream.toList();
            for (Path child : children) {
                if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                    deleteTree(child);
                    removedDirs++;
                } else {
                    try {
                        Files.deleteIfExists(child);
                    } catch (IOException exception) {
                        log.warn("清理预览工作目录残留失败 {}: {}", child, exception.getMessage());
                    }
                }
            }
        } catch (IOException exception) {
            log.warn("扫描预览工作目录失败 {}: {}", workRoot, exception.getMessage());
        }
        int removedTemps = 0;
        try (Stream<Path> stream = Files.walk(cacheRoot, 3)) {
            List<Path> temps = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().contains(".tmp-"))
                    .toList();
            for (Path temp : temps) {
                try {
                    if (Files.deleteIfExists(temp)) {
                        removedTemps++;
                    }
                } catch (IOException exception) {
                    log.warn("清理预览缓存临时文件失败 {}: {}", temp, exception.getMessage());
                }
            }
        } catch (IOException exception) {
            log.warn("扫描预览缓存临时文件失败 {}: {}", cacheRoot, exception.getMessage());
        }
        if (removedDirs > 0 || removedTemps > 0) {
            log.info("Preview startup cleanup removed {} orphan attempt dirs and {} temp files",
                    removedDirs, removedTemps);
        }
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> paths = stream.sorted(java.util.Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    log.warn("删除预览路径失败 {}: {}", path, exception.getMessage());
                }
            }
        } catch (IOException exception) {
            log.warn("遍历待删除预览路径失败 {}: {}", root, exception.getMessage());
        }
    }

    private static void restrictPermissions(Path path, boolean directory) {
        try {
            if (!FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                return;
            }
            if (Files.isSymbolicLink(path)) {
                return;
            }
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(
                    directory ? "rwx------" : "rw-------"));
        } catch (IOException | UnsupportedOperationException ignored) {
            // Windows 等非 POSIX 文件系统：保留默认继承 ACL
        }
    }

    private static Path resolveUnderBase(Path base, String configuredPath) {
        Path configured = Paths.get(configuredPath.trim());
        return (configured.isAbsolute() ? configured : base.resolve(configured)).normalize();
    }

    private static Path resolveBaseDirectory(Path workingDirectory) {
        Path current = workingDirectory.toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("backend").resolve("pom.xml"))
                    && Files.isDirectory(current.resolve("frontend"))) {
                return current;
            }
            current = current.getParent();
        }
        return workingDirectory.toAbsolutePath().normalize();
    }
}
