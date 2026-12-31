package com.spm.resource.service;

import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 资源文件的本地持久化存储与格式安全校验。
 *
 * <p>数据库只保存相对的 {@code storage_key}；文件本体位于 {@code SPM_STORAGE_ROOT} 下，且该目录
 * 不在 Nginx 静态资源根目录中。所有路径由服务端生成，原始文件名仅用于展示/下载响应头。</p>
 */
@Component
public class ResourceFileStore {

    private static final long DEFAULT_MAX_FILE_SIZE = 50L * 1024 * 1024;
    private static final long DEFAULT_CHUNK_SIZE = 5L * 1024 * 1024;
    private static final String DEFAULT_ALLOWED_EXTENSIONS = ".docx,.pptx,.md";
    private static final Set<String> OOXML_EXTENSIONS = Set.of(".docx", ".pptx");
    private static final long MAX_EXPANDED_BYTES = 200L * 1024 * 1024;
    private static final long MAX_ZIP_RATIO = 100L;
    private static final int MAX_ZIP_ENTRIES = 2048;

    private final Path root;
    private final Path tempDirectory;
    private final long maxFileSizeBytes;
    private final long chunkSizeBytes;
    private final List<String> allowedExtensions;

    public ResourceFileStore(Environment environment) {
        this.maxFileSizeBytes = positiveLong(
                environment.getProperty("SPM_STORAGE_MAX_FILE_SIZE_BYTES"),
                DEFAULT_MAX_FILE_SIZE,
                "SPM_STORAGE_MAX_FILE_SIZE_BYTES");
        this.chunkSizeBytes = positiveLong(
                environment.getProperty("SPM_STORAGE_CHUNK_SIZE_BYTES"),
                DEFAULT_CHUNK_SIZE,
                "SPM_STORAGE_CHUNK_SIZE_BYTES");
        if (chunkSizeBytes > maxFileSizeBytes) {
            throw new IllegalStateException("SPM_STORAGE_CHUNK_SIZE_BYTES 不能大于 SPM_STORAGE_MAX_FILE_SIZE_BYTES");
        }
        String configuredExtensions = environment.getProperty(
                "SPM_STORAGE_ALLOWED_EXTENSIONS", DEFAULT_ALLOWED_EXTENSIONS);
        this.allowedExtensions = parseExtensions(configuredExtensions);
        String configuredRoot = environment.getProperty("SPM_STORAGE_ROOT", "./data/files");
        this.root = resolveStorageRoot(
                Paths.get(System.getProperty("user.dir", ".")), configuredRoot);
        this.tempDirectory = root.resolve("tmp");
        try {
            Files.createDirectories(root);
            Files.createDirectories(root.resolve("blobs"));
            Files.createDirectories(root.resolve("uploads"));
            Files.createDirectories(tempDirectory);
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建资源存储目录: " + root, exception);
        }
    }

    public List<String> allowedExtensions() {
        return allowedExtensions;
    }

    public long maxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public long chunkSizeBytes() {
        return chunkSizeBytes;
    }

    /**
     * 原始文件名清理：去路径、去控制字符、限制长度。只用于展示与 Content-Disposition，不用于内部寻址。
     */
    public String sanitizeFileName(String original) {
        String value = original == null ? "" : original.replace('\\', '/');
        value = value.substring(value.lastIndexOf('/') + 1)
                .replaceAll("[\\p{Cntrl}]", "")
                .trim();
        if (value.isEmpty()) {
            value = "file";
        }
        if (value.length() > 255) {
            String extension = extensionOf(value);
            String suffix = allowedExtensions.contains(extension) ? extension : "";
            int baseLimit = 255 - suffix.length();
            value = value.substring(0, Math.max(1, baseLimit)) + suffix;
        }
        return value;
    }

    /**
     * 校验扩展名白名单并返回小写扩展名（含前导点）；不支持时返回 42201。
     */
    public String requireSupportedExtension(String fileName) {
        String extension = extensionOf(fileName);
        if (extension.isEmpty() || !allowedExtensions.contains(extension)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "不支持的文件类型，仅支持 " + String.join("、", allowedExtensions));
        }
        return extension;
    }

    public String mimeType(String extension) {
        return switch (extension) {
            case ".docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case ".pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case ".md" -> "text/markdown";
            default -> "application/octet-stream";
        };
    }

    public Path newTempFile() {
        try {
            return Files.createTempFile(tempDirectory, "spm-resource-", ".tmp");
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建上传临时文件", exception);
        }
    }

    public Path copyToTemp(MultipartFile file) {
        Path temp = newTempFile();
        try (InputStream inputStream = file.getInputStream()) {
            Files.copy(inputStream, temp, StandardCopyOption.REPLACE_EXISTING);
            return temp;
        } catch (IOException exception) {
            deleteQuietly(temp);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件写入失败，请稍后重试");
        }
    }

    public String sha256(Path path) {
        try (InputStream inputStream = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法计算文件 SHA-256", exception);
        }
    }

    /**
     * 上传前的内容强校验，遵循 D4 预研对零字节、格式伪装与 OOXML 容器的门禁要求。
     */
    public void validateContent(Path path, String extension) {
        long size;
        try {
            size = Files.size(path);
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取上传临时文件", exception);
        }
        if (size <= 0 || size > maxFileSizeBytes) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "文件大小必须大于 0 且不超过 " + maxFileSizeBytes + " 字节");
        }
        if (OOXML_EXTENSIONS.contains(extension)) {
            validateOoxml(path, extension, size);
        } else if (".md".equals(extension)) {
            validateMarkdown(path);
        } else {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "不支持的文件类型");
        }
    }

    public Path uploadDirectory(long uploadId) {
        return root.resolve("uploads").resolve(String.valueOf(uploadId));
    }

    public Path partPath(long uploadId, int partNumber) {
        return uploadDirectory(uploadId).resolve(partNumber + ".part");
    }

    public void createUploadDirectory(long uploadId) {
        try {
            Files.createDirectories(uploadDirectory(uploadId));
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建分片上传目录", exception);
        }
    }

    public void writePart(long uploadId, int partNumber, MultipartFile file) {
        Path directory = uploadDirectory(uploadId);
        try {
            Files.createDirectories(directory);
            Path target = partPath(uploadId, partNumber);
            Path temp = Files.createTempFile(directory, "part-", ".tmp");
            try (InputStream inputStream = file.getInputStream()) {
                Files.copy(inputStream, temp, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                deleteQuietly(temp);
            }
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "分片写入失败，请稍后重试");
        }
    }

    public boolean partExists(long uploadId, int partNumber, long expectedSize) {
        try {
            Path path = partPath(uploadId, partNumber);
            return Files.isRegularFile(path) && Files.size(path) == expectedSize;
        } catch (IOException exception) {
            return false;
        }
    }

    public void clearUpload(long uploadId) {
        deleteTree(uploadDirectory(uploadId));
    }

    /**
     * 将校验通过的临时文件发布为按 SHA-256 寻址的 blob；同内容天然秒传，不覆盖已有 blob。
     *
     * @return 相对 storage_key
     */
    public String publishBlob(Path temp, String sha256) {
        String storageKey = storageKeyFor(sha256);
        Path target = root.resolve(storageKey).normalize();
        try {
            Files.createDirectories(target.getParent());
            if (Files.exists(target)) {
                deleteQuietly(temp);
            } else {
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, target);
                }
            }
            return storageKey;
        } catch (IOException exception) {
            deleteQuietly(temp);
            throw new IllegalStateException("无法发布资源文件", exception);
        }
    }

    public Path resolveStorageKey(String storageKey) {
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalStateException("非法的资源存储路径");
        }
        return resolved;
    }

    public long blobSize(String storageKey) {
        try {
            return Files.size(resolveStorageKey(storageKey));
        } catch (IOException exception) {
            return -1;
        }
    }

    public void deleteStorageKeyIfExists(String storageKey) {
        try {
            Files.deleteIfExists(resolveStorageKey(storageKey));
        } catch (IOException ignored) {
            // 元数据已经删除；物理垃圾文件可由运维清理，不影响接口结果。
        }
    }

    public void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 临时文件删除失败不覆盖主流程错误。
        }
    }

    public void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var paths = Files.walk(path)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(this::deleteQuietly);
        } catch (IOException ignored) {
            // 剩余分片目录不影响数据库状态，由后续清理或运维处理。
        }
    }

    private void validateOoxml(Path path, String extension, long compressedSize) {
        boolean contentTypesFound = false;
        boolean mainPartFound = false;
        String mainPart = ".docx".equals(extension) ? "word/document.xml" : "ppt/presentation.xml";
        long expandedSize = 0;
        int entries = 0;
        try (ZipFile zip = new ZipFile(path.toFile(), StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> enumeration = zip.entries();
            while (enumeration.hasMoreElements()) {
                ZipEntry entry = enumeration.nextElement();
                entries += 1;
                if (entries > MAX_ZIP_ENTRIES) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "文件内部条目过多，无法安全处理");
                }
                expandedSize += Math.max(0L, entry.getSize());
                if (expandedSize > MAX_EXPANDED_BYTES
                        || expandedSize > Math.max(1L, compressedSize) * MAX_ZIP_RATIO) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "文件解压后体积超出安全限制");
                }
                if ("[Content_Types].xml".equals(entry.getName())) {
                    contentTypesFound = true;
                }
                if (mainPart.equals(entry.getName())) {
                    mainPartFound = true;
                }
            }
        } catch (BusinessException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "文件不是有效的 Word/PPT 文档（OOXML 容器校验失败）");
        }
        if (!contentTypesFound || !mainPartFound) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "文件不是有效的 Word/PPT 文档（缺少必要容器部件）");
        }
    }

    private void validateMarkdown(Path path) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try (Reader reader = new InputStreamReader(Files.newInputStream(path), decoder)) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                for (int index = 0; index < read; index++) {
                    if (buffer[index] == '\0') {
                        throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                                "Markdown 文件包含 NUL 字符，无法处理");
                    }
                }
            }
        } catch (BusinessException exception) {
            throw exception;
        } catch (CharacterCodingException exception) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Markdown 文件不是有效的 UTF-8 文本");
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文件读取失败，请稍后重试");
        }
    }

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot <= 0 || dot == lower.length() - 1) {
            return "";
        }
        String extension = lower.substring(dot);
        return extension.matches("\\.[a-z0-9]+") ? extension : "";
    }

    private String storageKeyFor(String sha256) {
        return "blobs/" + sha256.substring(0, 2) + "/" + sha256;
    }

    private static long positiveLong(String configured, long defaultValue, String name) {
        if (configured == null || configured.isBlank()) {
            return defaultValue;
        }
        try {
            long value = Long.parseLong(configured.trim());
            if (value <= 0) {
                throw new NumberFormatException("not positive");
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(name + " 必须是正整数");
        }
    }

    private static List<String> parseExtensions(String configured) {
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException("SPM_STORAGE_ALLOWED_EXTENSIONS 不能为空");
        }
        List<String> values = new ArrayList<>();
        for (String part : configured.split(",")) {
            String extension = part.trim().toLowerCase(Locale.ROOT);
            if (!extension.matches("\\.[a-z0-9]+")) {
                throw new IllegalStateException("SPM_STORAGE_ALLOWED_EXTENSIONS 含非法扩展名: " + part);
            }
            values.add(extension);
        }
        return Collections.unmodifiableList(values.stream().distinct().sorted().toList());
    }

    private static Path resolveStorageRoot(Path workingDirectory, String configuredPath) {
        Path normalizedWorkingDirectory = workingDirectory.toAbsolutePath().normalize();
        Path current = normalizedWorkingDirectory;
        Path base = normalizedWorkingDirectory;
        while (current != null) {
            if (Files.isRegularFile(current.resolve("backend").resolve("pom.xml"))
                    && Files.isDirectory(current.resolve("frontend"))) {
                base = current;
                break;
            }
            current = current.getParent();
        }
        Path configured = Paths.get(configuredPath.trim());
        return (configured.isAbsolute() ? configured : base.resolve(configured)).normalize();
    }
}
