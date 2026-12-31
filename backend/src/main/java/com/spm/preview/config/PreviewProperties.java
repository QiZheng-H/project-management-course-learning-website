package com.spm.preview.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 在线预览的可配置属性，全部支持通过环境变量覆盖（见 application.yml 中的 SPM_PREVIEW_*）。
 */
@ConfigurationProperties(prefix = "app.preview")
public class PreviewProperties {

    private String cacheRoot = "./data/preview";
    private String workRoot = "./data/preview-work";
    private int maxConcurrency = 2;
    private int queueCapacity = 8;
    private Duration timeout = Duration.ofSeconds(60);
    private int maxAttempts = 2;
    private long maxSourceBytes = 50L * 1024 * 1024;
    private long maxPdfBytes = 100L * 1024 * 1024;
    private int maxPdfPages = 500;
    private String converterVersion = "26.2.4";
    private String libreOfficeExecutable = "";

    @PostConstruct
    void validate() {
        if (cacheRoot == null || cacheRoot.isBlank()) {
            throw new IllegalArgumentException("app.preview.cache-root 不能为空");
        }
        if (workRoot == null || workRoot.isBlank()) {
            throw new IllegalArgumentException("app.preview.work-root 不能为空");
        }
        if (maxConcurrency < 1 || maxConcurrency > 8) {
            throw new IllegalArgumentException("app.preview.max-concurrency 必须在 1–8 之间");
        }
        if (queueCapacity < 1 || queueCapacity > 100) {
            throw new IllegalArgumentException("app.preview.queue-capacity 必须在 1–100 之间");
        }
        if (timeout == null || timeout.isZero() || timeout.isNegative() || timeout.compareTo(Duration.ofMinutes(10)) > 0) {
            throw new IllegalArgumentException("app.preview.timeout 必须大于 0 且不超过 10 分钟");
        }
        if (maxAttempts < 1 || maxAttempts > 3) {
            throw new IllegalArgumentException("app.preview.max-attempts 必须在 1–3 之间");
        }
        if (maxSourceBytes <= 0) {
            throw new IllegalArgumentException("app.preview.max-source-bytes 必须大于 0");
        }
        if (maxPdfBytes <= 0 || maxPdfBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("app.preview.max-pdf-bytes 必须大于 0 且不超过 2 GiB");
        }
        if (maxPdfPages < 1 || maxPdfPages > 5000) {
            throw new IllegalArgumentException("app.preview.max-pdf-pages 必须在 1–5000 之间");
        }
        if (converterVersion == null || converterVersion.isBlank()) {
            throw new IllegalArgumentException("app.preview.converter-version 不能为空");
        }
        if (libreOfficeExecutable == null) {
            libreOfficeExecutable = "";
        } else {
            libreOfficeExecutable = libreOfficeExecutable.trim();
        }
        cacheRoot = cacheRoot.trim();
        workRoot = workRoot.trim();
        converterVersion = converterVersion.trim();
    }

    public String getCacheRoot() {
        return cacheRoot;
    }

    public void setCacheRoot(String cacheRoot) {
        this.cacheRoot = cacheRoot;
    }

    public String getWorkRoot() {
        return workRoot;
    }

    public void setWorkRoot(String workRoot) {
        this.workRoot = workRoot;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public long getMaxSourceBytes() {
        return maxSourceBytes;
    }

    public void setMaxSourceBytes(long maxSourceBytes) {
        this.maxSourceBytes = maxSourceBytes;
    }

    public long getMaxPdfBytes() {
        return maxPdfBytes;
    }

    public void setMaxPdfBytes(long maxPdfBytes) {
        this.maxPdfBytes = maxPdfBytes;
    }

    public int getMaxPdfPages() {
        return maxPdfPages;
    }

    public void setMaxPdfPages(int maxPdfPages) {
        this.maxPdfPages = maxPdfPages;
    }

    public String getConverterVersion() {
        return converterVersion;
    }

    public void setConverterVersion(String converterVersion) {
        this.converterVersion = converterVersion;
    }

    public String getLibreOfficeExecutable() {
        return libreOfficeExecutable;
    }

    public void setLibreOfficeExecutable(String libreOfficeExecutable) {
        this.libreOfficeExecutable = libreOfficeExecutable;
    }
}
