package com.spm.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 解析 H2 文件数据库落点。
 *
 * <p>相对路径一律以仓库根目录为基准（向上查找同时包含 backend/pom.xml 与 frontend 的目录）；
 * 若从仓库外启动打包后的 JAR，则退回当前工作目录。这样无论从仓库根目录还是 backend/ 启动，
 * 默认文件都落在仓库根目录 data/spm.mv.db，不会在 backend/ 等未忽略位置生成数据库文件。</p>
 */
public final class DatabasePathResolver {

    private static final Path DEFAULT_DATABASE_NAME = Path.of("data", "spm");

    private DatabasePathResolver() {
    }

    public static Path resolve(Path workingDirectory, String configuredPath) {
        Path normalizedWorkingDirectory = workingDirectory.toAbsolutePath().normalize();
        Path repositoryRoot = findRepositoryRoot(normalizedWorkingDirectory);
        Path baseDirectory = repositoryRoot == null ? normalizedWorkingDirectory : repositoryRoot;

        if (configuredPath == null || configuredPath.isBlank()) {
            return baseDirectory.resolve(DEFAULT_DATABASE_NAME).normalize();
        }

        Path configured = Paths.get(configuredPath.trim());
        if (configured.isAbsolute()) {
            return configured.normalize();
        }
        return baseDirectory.resolve(configured).normalize();
    }

    private static Path findRepositoryRoot(Path workingDirectory) {
        Path current = workingDirectory;
        while (current != null) {
            boolean hasBackendPom = Files.isRegularFile(current.resolve("backend").resolve("pom.xml"));
            boolean hasFrontend = Files.isDirectory(current.resolve("frontend"));
            if (hasBackendPom && hasFrontend) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }
}
