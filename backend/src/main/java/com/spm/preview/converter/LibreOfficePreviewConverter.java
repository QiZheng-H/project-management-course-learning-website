package com.spm.preview.converter;

import com.spm.preview.config.PreviewProperties;
import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 基于 LibreOffice headless 的 Office → PDF 转换器。
 *
 * <p>安全与稳定性要点（对应 D4 预研结论）：</p>
 * <ul>
 *   <li>可执行文件路径可配置，缺省按 PATH 与常见安装位置探测；不把本机路径写死为唯一方式。</li>
 *   <li>每次尝试使用独立 attempt 目录、独立 UserInstallation profile、独立 outdir，并复制源文件到
 *       attempt 内，避免共享配置/锁文件与并发互相污染。</li>
 *   <li>最小化环境变量，stdout/stderr 重定向到 attempt 内日志文件，避免管道缓冲区写满导致子进程挂起。</li>
 *   <li>超时或线程中断时终止整个进程树（Windows 使用 taskkill /T /F，同时兜底 destroyForcibly）。</li>
 *   <li>LibreOffice 对损坏/伪装输入也可能退出 0，因此退出码只作为失败信号之一；输出必须再经
 *       PdfOutputValidator 校验。</li>
 * </ul>
 */
@Component
public class LibreOfficePreviewConverter implements OfficePreviewConverter {

    private static final Logger log = LoggerFactory.getLogger(LibreOfficePreviewConverter.class);

    private static final String FILTER_DOCX = "pdf:writer_pdf_Export";
    private static final String FILTER_PPTX = "pdf:impress_pdf_Export";
    private static final int LOG_SNIPPET_BYTES = 2048;
    private static final long TERMINATE_GRACE_SECONDS = 5L;

    private static final Set<String> WINDOWS_ENV_KEYS = Set.of(
            "systemroot", "systemdrive", "windir", "temp", "tmp", "path", "userprofile",
            "appdata", "localappdata", "comspec", "number_of_processors", "os",
            "processor_architecture", "pathext", "homedrive", "homepath", "programfiles",
            "programfiles(x86)", "programdata");
    private static final Set<String> POSIX_ENV_KEYS = Set.of(
            "home", "path", "lang", "lc_all", "tmpdir", "user", "logname");

    private final PreviewProperties properties;

    public LibreOfficePreviewConverter(PreviewProperties properties) {
        this.properties = properties;
    }

    @Override
    public String converterId() {
        return "libreoffice-" + properties.getConverterVersion();
    }

    @Override
    public boolean isAvailable() {
        return resolveExecutable() != null;
    }

    @Override
    public Path convert(Path sourceFile, String sourceExtension, Path attemptDirectory, Duration timeout)
            throws PreviewConversionException {
        if (sourceFile == null || !Files.isRegularFile(sourceFile)) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_SOURCE_INVALID,
                    "预览源文件不存在或已变更");
        }
        String filter = filterFor(sourceExtension);
        Path executable = resolveExecutable();
        if (executable == null) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_UNAVAILABLE,
                    "未找到可用的 LibreOffice 可执行文件，请配置 app.preview.libreoffice-executable");
        }
        if (attemptDirectory == null) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE,
                    "预览尝试目录未初始化");
        }
        Path attemptRoot = attemptDirectory.toAbsolutePath().normalize();
        Path inputDir = attemptRoot.resolve("in");
        Path outDir = attemptRoot.resolve("out");
        Path profileDir = attemptRoot.resolve("profile");
        Path logsDir = attemptRoot.resolve("logs");
        Path tmpDir = attemptRoot.resolve("tmp");
        Path inputFile = inputDir.resolve("document" + sourceExtension);
        Path stdoutFile = logsDir.resolve("stdout.log");
        Path stderrFile = logsDir.resolve("stderr.log");

        try {
            Files.createDirectories(inputDir);
            Files.createDirectories(outDir);
            Files.createDirectories(profileDir);
            Files.createDirectories(logsDir);
            Files.createDirectories(tmpDir);
            Files.copy(sourceFile, inputFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE,
                    "无法准备 LibreOffice 转换工作目录: " + exception.getMessage(), exception);
        }

        List<String> command = List.of(
                executable.toString(),
                "--headless",
                "--norestore",
                "--invisible",
                "--nodefault",
                "--nolockcheck",
                "--nologo",
                "--nofirststartwizard",
                "-env:UserInstallation=" + profileDir.toUri().toASCIIString(),
                "--convert-to", filter,
                "--outdir", outDir.toString(),
                inputFile.toString());
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.directory(attemptRoot.toFile());
        processBuilder.redirectInput(ProcessBuilder.Redirect.from(new File(nullDevice())));
        processBuilder.redirectOutput(ProcessBuilder.Redirect.to(stdoutFile.toFile()));
        processBuilder.redirectError(ProcessBuilder.Redirect.to(stderrFile.toFile()));
        applyMinimalEnvironment(processBuilder.environment());
        processBuilder.environment().put("TMPDIR", tmpDir.toString());
        if (isWindows()) {
            processBuilder.environment().put("TEMP", tmpDir.toString());
            processBuilder.environment().put("TMP", tmpDir.toString());
        }

        Process process;
        try {
            process = processBuilder.start();
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_FAILED,
                    "无法启动 LibreOffice（" + executable + "）: " + exception.getMessage(), exception);
        }

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            terminateProcessTree(process);
            Thread.currentThread().interrupt();
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_FAILED,
                    "LibreOffice 转换被中断，进程树已清理", exception);
        }
        if (!finished) {
            terminateProcessTree(process);
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_TIMEOUT,
                    "LibreOffice 转换超时（" + timeout.toMillis() + " ms），进程树已终止");
        }

        int exitCode = process.exitValue();
        String stdoutSnippet = readSnippet(stdoutFile);
        String stderrSnippet = readSnippet(stderrFile);
        if (exitCode != 0) {
            String combined = ("stderr=" + stderrSnippet + " stdout=" + stdoutSnippet).trim();
            PreviewFailureCode code = looksLikeOutputWriteFailure(combined)
                    ? PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE
                    : PreviewFailureCode.PREVIEW_CONVERTER_FAILED;
            throw new PreviewConversionException(code,
                    "LibreOffice 退出码 " + exitCode + "：" + truncate(combined, 1200));
        }
        return locateSinglePdf(outDir, attemptRoot);
    }

    private static String filterFor(String extension) throws PreviewConversionException {
        if (".docx".equals(extension)) {
            return FILTER_DOCX;
        }
        if (".pptx".equals(extension)) {
            return FILTER_PPTX;
        }
        throw new PreviewConversionException(PreviewFailureCode.PREVIEW_SOURCE_INVALID,
                "LibreOffice 转换器不支持该扩展名: " + extension);
    }

    private static Path locateSinglePdf(Path outDir, Path attemptRoot) throws PreviewConversionException {
        List<Path> pdfs = new ArrayList<>();
        try (Stream<Path> stream = Files.list(outDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .forEach(pdfs::add);
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                    "无法读取 LibreOffice 输出目录: " + exception.getMessage(), exception);
        }
        if (pdfs.isEmpty()) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                    "LibreOffice 退出码为 0 但未产出 PDF（输入可能损坏、为空或格式伪装）");
        }
        if (pdfs.size() > 1) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                    "LibreOffice 产出了多个 PDF 文件，无法确定唯一预览产物");
        }
        Path pdf = pdfs.get(0).toAbsolutePath().normalize();
        if (!pdf.startsWith(attemptRoot)) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                    "LibreOffice 输出路径越出尝试目录");
        }
        return pdf;
    }

    private static boolean looksLikeOutputWriteFailure(String output) {
        String lower = output.toLowerCase(Locale.ROOT);
        return lower.contains("impl_store") || lower.contains("failed: 0xc10")
                || lower.contains("write error") || lower.contains("permission denied")
                || lower.contains("access is denied") || lower.contains("could not create")
                || lower.contains("error area: io");
    }

    private Path resolveExecutable() {
        String configured = properties.getLibreOfficeExecutable();
        if (configured != null && !configured.isBlank()) {
            try {
                Path path = Paths.get(configured.trim());
                return Files.isRegularFile(path) ? path.toAbsolutePath().normalize() : null;
            } catch (InvalidPathException exception) {
                return null;
            }
        }
        List<String> names = isWindows()
                ? List.of("soffice.com", "soffice.exe", "soffice")
                : List.of("soffice", "libreoffice");
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null && !pathEnv.isBlank()) {
            for (String dir : pathEnv.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                if (dir == null || dir.isBlank()) {
                    continue;
                }
                for (String name : names) {
                    Path candidate;
                    try {
                        candidate = Paths.get(dir.trim(), name);
                    } catch (InvalidPathException exception) {
                        continue;
                    }
                    if (Files.isRegularFile(candidate)) {
                        return candidate.toAbsolutePath().normalize();
                    }
                }
            }
        }
        for (Path candidate : knownInstallLocations()) {
            if (Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    private static List<Path> knownInstallLocations() {
        List<Path> candidates = new ArrayList<>();
        if (isWindows()) {
            String programFiles = env("ProgramFiles", "C:\\Program Files");
            String programFilesX86 = env("ProgramFiles(x86)", "C:\\Program Files (x86)");
            for (String base : List.of(programFiles, programFilesX86)) {
                Path programDir = Path.of(base, "LibreOffice", "program");
                candidates.add(programDir.resolve("soffice.com"));
                candidates.add(programDir.resolve("soffice.exe"));
            }
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                Path portableRoot = Path.of(localAppData, "spm-d4");
                if (Files.isDirectory(portableRoot)) {
                    try (Stream<Path> stream = Files.list(portableRoot)) {
                        stream.filter(Files::isDirectory)
                                .filter(path -> path.getFileName().toString().startsWith("LibreOfficePortable-"))
                                .sorted()
                                .forEach(path -> {
                                    Path programDir = path.resolve("App").resolve("libreoffice").resolve("program");
                                    candidates.add(programDir.resolve("soffice.com"));
                                    candidates.add(programDir.resolve("soffice.exe"));
                                });
                    } catch (IOException exception) {
                        log.debug("扫描便携版 LibreOffice 目录失败: {}", exception.getMessage());
                    }
                }
            }
        } else {
            candidates.add(Path.of("/usr/bin/soffice"));
            candidates.add(Path.of("/usr/bin/libreoffice"));
            candidates.add(Path.of("/usr/lib/libreoffice/program/soffice"));
            candidates.add(Path.of("/usr/local/bin/soffice"));
            candidates.add(Path.of("/opt/libreoffice/program/soffice"));
            candidates.add(Path.of("/Applications/LibreOffice.app/Contents/MacOS/soffice"));
            Path opt = Path.of("/opt");
            if (Files.isDirectory(opt)) {
                try (Stream<Path> stream = Files.list(opt)) {
                    stream.filter(Files::isDirectory)
                            .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("libreoffice"))
                            .sorted()
                            .forEach(path -> candidates.add(path.resolve("program").resolve("soffice")));
                } catch (IOException exception) {
                    log.debug("扫描 /opt LibreOffice 目录失败: {}", exception.getMessage());
                }
            }
        }
        return candidates;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static void applyMinimalEnvironment(Map<String, String> target) {
        Set<String> allowed = isWindows() ? WINDOWS_ENV_KEYS : POSIX_ENV_KEYS;
        target.clear();
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            if (allowed.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                target.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static String nullDevice() {
        return isWindows() ? "NUL" : "/dev/null";
    }

    private static String readSnippet(Path logFile) {
        try {
            if (!Files.isRegularFile(logFile)) {
                return "";
            }
            byte[] bytes = Files.readAllBytes(logFile);
            int length = Math.min(bytes.length, LOG_SNIPPET_BYTES);
            return new String(bytes, 0, length, StandardCharsets.UTF_8).trim();
        } catch (IOException exception) {
            return "";
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value == null ? "" : value;
        }
        return value.substring(0, maxLength) + "…";
    }

    /**
     * 可靠清理进程树：先快照后代，Windows 上调用 taskkill /T /F，最后 destroyForcibly 兜底并等待退出。
     */
    static void terminateProcessTree(Process process) {
        if (process == null) {
            return;
        }
        List<ProcessHandle> descendants = new ArrayList<>();
        try {
            process.descendants().forEach(descendants::add);
        } catch (RuntimeException exception) {
            log.debug("无法枚举 LibreOffice 子进程: {}", exception.getMessage());
        }
        if (isWindows()) {
            String taskkill = "taskkill";
            String systemRoot = System.getenv("SystemRoot");
            if (systemRoot != null && !systemRoot.isBlank()) {
                Path candidate = Path.of(systemRoot, "System32", "taskkill.exe");
                if (Files.isRegularFile(candidate)) {
                    taskkill = candidate.toString();
                }
            }
            try {
                Process killer = new ProcessBuilder(
                        taskkill, "/PID", String.valueOf(process.pid()), "/T", "/F")
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                if (!killer.waitFor(TERMINATE_GRACE_SECONDS, TimeUnit.SECONDS)) {
                    killer.destroyForcibly();
                }
            } catch (IOException exception) {
                log.warn("taskkill 清理 LibreOffice 进程树失败: {}", exception.getMessage());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        for (ProcessHandle handle : descendants) {
            try {
                handle.destroyForcibly();
            } catch (RuntimeException ignored) {
                // 进程可能已退出
            }
        }
        try {
            process.descendants().forEach(handle -> {
                try {
                    handle.destroyForcibly();
                } catch (RuntimeException ignored) {
                    // 进程可能已退出
                }
            });
        } catch (RuntimeException ignored) {
            // 进程可能已退出
        }
        process.destroyForcibly();
        try {
            process.waitFor(TERMINATE_GRACE_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
