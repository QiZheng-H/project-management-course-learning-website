package com.spm.preview.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.preview.config.PreviewProperties;
import com.spm.preview.converter.OfficePreviewConverter;
import com.spm.preview.dto.PreviewDtos.ResourcePreviewData;
import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import com.spm.preview.model.PreviewRenderMode;
import com.spm.preview.model.PreviewStatus;
import com.spm.resource.dto.ResourceDtos.ResourceData;
import com.spm.resource.service.ResourceDeletedEvent;
import com.spm.resource.service.ResourceFileStore;
import com.spm.resource.service.ResourceService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 1.3.4 资源在线预览服务。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>权限复用 {@link ResourceService#openPreviewSource}，与下载完全一致（含未发布/未选课/非教学范围）。</li>
 *   <li>Office 转换提交到有界线程池后立即返回 202，由前端轮询状态；Web 线程不等待 LibreOffice。</li>
 *   <li>同一资源（resourceId + sha256 + 转换器版本）的并发请求单飞合并，只占用一个队列名额。</li>
 *   <li>转换在独立 attempt 目录内执行，成功后经 PdfOutputValidator 校验再原子发布到缓存；失败返回稳定错误码，
 *       不删除源文件，原件下载始终可用。</li>
 *   <li>Markdown 直接返回源文件原文（带 nosniff/CSP/私有缓存头），安全渲染由前端 markdown-it + DOMPurify 完成。</li>
 * </ul>
 */
@Service
public class PreviewService {

    private static final Logger log = LoggerFactory.getLogger(PreviewService.class);
    private static final String MARKDOWN_EXTENSION = ".md";
    private static final Set<String> OFFICE_EXTENSIONS = Set.of(".docx", ".pptx");
    private static final long RETRY_BACKOFF_MILLIS = 250L;
    private static final String CACHE_SCHEMA_VERSION = "pdf-v1";

    private final ResourceService resourceService;
    private final ResourceFileStore fileStore;
    private final OfficePreviewConverter converter;
    private final PreviewProperties properties;
    private final PreviewCache cache;
    private final PdfOutputValidator outputValidator;
    private final ThreadPoolExecutor executor;
    private final Map<String, PreviewJob> jobs = new ConcurrentHashMap<>();
    private final Object submitLock = new Object();

    public PreviewService(ResourceService resourceService,
                          ResourceFileStore fileStore,
                          OfficePreviewConverter converter,
                          PreviewProperties properties,
                          PreviewCache cache,
                          PdfOutputValidator outputValidator) {
        this.resourceService = resourceService;
        this.fileStore = fileStore;
        this.converter = converter;
        this.properties = properties;
        this.cache = cache;
        this.outputValidator = outputValidator;
        AtomicInteger threadIndex = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(
                properties.getMaxConcurrency(),
                properties.getMaxConcurrency(),
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(properties.getQueueCapacity()),
                runnable -> {
                    Thread thread = new Thread(runnable,
                            "spm-preview-" + threadIndex.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
        log.info("Preview conversion pool initialized: maxConcurrency={}, queueCapacity={}, timeout={}, maxAttempts={}, converter={}",
                properties.getMaxConcurrency(), properties.getQueueCapacity(), properties.getTimeout(),
                properties.getMaxAttempts(), converter.converterId());
    }

    /**
     * 查询当前预览状态，不触发转换。
     */
    public ResourcePreviewData getPreview(UserPrincipal principal, long resourceId) {
        ResourceService.PreviewSource source = resourceService.openPreviewSource(principal, resourceId);
        ResourceData resource = source.resource();
        String extension = normalizedExtension(resource);
        validateTypeAndSize(extension, resource);
        if (MARKDOWN_EXTENSION.equals(extension)) {
            return descriptor(resource, PreviewRenderMode.MARKDOWN, PreviewStatus.READY, null);
        }
        String cacheKey = cacheKey(resource, extension);
        if (cache.isReady(resourceId, cacheKey)) {
            return descriptor(resource, PreviewRenderMode.PDF, PreviewStatus.READY, null);
        }
        PreviewJob job = jobs.get(cacheKey);
        if (job != null) {
            PreviewJob.PreviewSnapshot snapshot = job.snapshot();
            if (snapshot.status() == PreviewStatus.READY) {
                // 缓存被人工/运维清理后，READY 任务不再可信，回到未开始状态。
                jobs.remove(cacheKey, job);
            } else if (snapshot.status() != PreviewStatus.NOT_STARTED) {
                return descriptor(resource, PreviewRenderMode.PDF, snapshot.status(), snapshot);
            }
        }
        return descriptor(resource, PreviewRenderMode.PDF, PreviewStatus.NOT_STARTED, null);
    }

    /**
     * 请求开始预览：Markdown 直接 READY；Office 首次请求入队并返回 202，
     * 已就绪/已失败可重试/等待中则返回当前状态。
     */
    public PreviewStart startPreview(UserPrincipal principal, long resourceId) {
        ResourceService.PreviewSource source = resourceService.openPreviewSource(principal, resourceId);
        ResourceData resource = source.resource();
        String extension = normalizedExtension(resource);
        validateTypeAndSize(extension, resource);
        validateSourceContent(source.path(), extension);
        if (MARKDOWN_EXTENSION.equals(extension)) {
            return new PreviewStart(
                    descriptor(resource, PreviewRenderMode.MARKDOWN, PreviewStatus.READY, null), false);
        }
        String cacheKey = cacheKey(resource, extension);
        if (cache.isReady(resourceId, cacheKey)) {
            return new PreviewStart(
                    descriptor(resource, PreviewRenderMode.PDF, PreviewStatus.READY, null), false);
        }
        if (!converter.isAvailable()) {
            throw new BusinessException(ErrorCode.PREVIEW_CONVERTER_UNAVAILABLE);
        }
        PreviewJob job;
        synchronized (submitLock) {
            if (cache.isReady(resourceId, cacheKey)) {
                return new PreviewStart(
                        descriptor(resource, PreviewRenderMode.PDF, PreviewStatus.READY, null), false);
            }
            PreviewJob existing = jobs.get(cacheKey);
            if (existing != null) {
                PreviewJob.PreviewSnapshot snapshot = existing.snapshot();
                if (snapshot.status() == PreviewStatus.QUEUED || snapshot.status() == PreviewStatus.CONVERTING) {
                    job = existing;
                } else {
                    jobs.remove(cacheKey, existing);
                    if (cache.isReady(resourceId, cacheKey)) {
                        return new PreviewStart(
                                descriptor(resource, PreviewRenderMode.PDF, PreviewStatus.READY, null), false);
                    }
                    job = submitLocked(cacheKey, source, extension);
                }
            } else {
                job = submitLocked(cacheKey, source, extension);
            }
        }
        PreviewJob.PreviewSnapshot snapshot = job.snapshot();
        boolean accepted = switch (snapshot.status()) {
            case QUEUED, CONVERTING -> true;
            default -> false;
        };
        PreviewStatus status = snapshot.status() == PreviewStatus.READY
                ? PreviewStatus.READY
                : (snapshot.status() == PreviewStatus.NOT_STARTED ? PreviewStatus.QUEUED : snapshot.status());
        return new PreviewStart(
                descriptor(resource, PreviewRenderMode.PDF, status, snapshot), accepted);
    }

    /**
     * 读取预览内容：Markdown 返回原文 Path；Office 仅当缓存 PDF 就绪时返回其 Path。
     * 未就绪/失败分别返回 409 稳定错误码，前端提示稍后重试或下载原件。
     */
    public PreviewContent openPreviewContent(UserPrincipal principal, long resourceId) {
        ResourceService.PreviewSource source = resourceService.openPreviewSource(principal, resourceId);
        ResourceData resource = source.resource();
        String extension = normalizedExtension(resource);
        validateTypeAndSize(extension, resource);
        if (MARKDOWN_EXTENSION.equals(extension)) {
            return new PreviewContent("text/markdown; charset=utf-8", source.path(),
                    resource.fileSize(), resource.fileName());
        }
        String cacheKey = cacheKey(resource, extension);
        if (cache.isReady(resourceId, cacheKey)) {
            Path pdf = cache.cacheFile(resourceId, cacheKey);
            long size;
            try {
                size = Files.size(pdf);
            } catch (IOException exception) {
                throw new BusinessException(ErrorCode.PREVIEW_FAILED, "预览生成失败，请下载原文件");
            }
            return new PreviewContent("application/pdf", pdf, size, "preview-" + resourceId + ".pdf");
        }
        PreviewJob job = jobs.get(cacheKey);
        PreviewJob.PreviewSnapshot snapshot = job == null ? null : job.snapshot();
        if (snapshot != null && snapshot.status() == PreviewStatus.FAILED) {
            throw new BusinessException(ErrorCode.PREVIEW_FAILED, "预览生成失败，请下载原文件");
        }
        throw new BusinessException(ErrorCode.PREVIEW_NOT_READY, "预览尚未生成，请稍后重试");
    }

    /**
     * 资源删除后立即失效其预览缓存，并取消仍在排队/执行的转换，避免删除后重新写出缓存。
     */
    @EventListener
    public void onResourceDeleted(ResourceDeletedEvent event) {
        long resourceId = event.resourceId();
        for (Map.Entry<String, PreviewJob> entry : jobs.entrySet()) {
            PreviewJob job = entry.getValue();
            if (job.resourceId() == resourceId && jobs.remove(entry.getKey(), job)) {
                job.cancel();
                Future<?> future = job.future();
                if (future != null) {
                    future.cancel(true);
                }
            }
        }
        cache.evictResource(resourceId);
    }

    @PreDestroy
    public void shutdown() {
        for (PreviewJob job : jobs.values()) {
            job.cancel();
            Future<?> future = job.future();
            if (future != null) {
                future.cancel(true);
            }
        }
        jobs.clear();
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("预览转换线程池未在 5 秒内完全退出");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private PreviewJob submitLocked(String cacheKey, ResourceService.PreviewSource source, String extension) {
        ResourceData resource = source.resource();
        PreviewJob job = new PreviewJob(cacheKey, resource.id());
        jobs.put(cacheKey, job);
        try {
            Future<?> future = executor.submit(() -> runJob(job, source.path(), extension, resource.id()));
            job.setFuture(future);
        } catch (RejectedExecutionException exception) {
            jobs.remove(cacheKey, job);
            throw new BusinessException(ErrorCode.PREVIEW_QUEUE_FULL);
        }
        return job;
    }

    private void runJob(PreviewJob job, Path sourcePath, String extension, long resourceId) {
        int maxAttempts = properties.getMaxAttempts();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (job.isCancelled()) {
                return;
            }
            if (attempt > 1) {
                try {
                    Thread.sleep(RETRY_BACKOFF_MILLIS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    job.markFailed(PreviewFailureCode.PREVIEW_CONVERTER_FAILED);
                    return;
                }
                if (job.isCancelled()) {
                    return;
                }
            }
            if (!job.markConverting(attempt)) {
                return;
            }
            Path attemptDirectory = null;
            try {
                if (!Files.isRegularFile(sourcePath)) {
                    throw new PreviewConversionException(PreviewFailureCode.PREVIEW_SOURCE_INVALID,
                            "源文件在转换前已不可用");
                }
                attemptDirectory = cache.createAttemptDirectory();
                Path rawPdf = converter.convert(sourcePath, extension, attemptDirectory, properties.getTimeout());
                outputValidator.validate(rawPdf, properties.getMaxPdfBytes(), properties.getMaxPdfPages());
                if (job.isCancelled()) {
                    return;
                }
                cache.publish(resourceId, job.cacheKey(), rawPdf);
                if (job.isCancelled()) {
                    cache.evictResource(resourceId);
                    return;
                }
                job.markReady();
                log.info("Preview ready resourceId={} attempts={}", resourceId, attempt);
                return;
            } catch (PreviewConversionException exception) {
                boolean retry = exception.getCode().isRetryable()
                        && attempt < maxAttempts && !job.isCancelled();
                log.warn("Preview conversion failed resourceId={} code={} attempt={}/{} retry={} detail={}",
                        resourceId, exception.getCode(), attempt, maxAttempts, retry, exception.getDetail());
                if (!retry) {
                    job.markFailed(exception.getCode());
                    return;
                }
            } catch (Exception exception) {
                boolean retry = attempt < maxAttempts && !job.isCancelled();
                log.error("Preview conversion error resourceId={} attempt={}/{} retry={}",
                        resourceId, attempt, maxAttempts, retry, exception);
                if (!retry) {
                    job.markFailed(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE);
                    return;
                }
            } finally {
                if (attemptDirectory != null) {
                    cache.deleteAttemptTree(attemptDirectory);
                }
            }
        }
    }

    private void validateTypeAndSize(String extension, ResourceData resource) {
        if (MARKDOWN_EXTENSION.equals(extension)) {
            validateSourceSize(resource);
            return;
        }
        if (!OFFICE_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.PREVIEW_UNSUPPORTED_TYPE,
                    "该资源类型暂不支持在线预览，仅支持 .docx、.pptx、.md");
        }
        validateSourceSize(resource);
    }

    private void validateSourceSize(ResourceData resource) {
        if (resource.fileSize() <= 0) {
            throw new BusinessException(ErrorCode.PREVIEW_SOURCE_INVALID, "资源文件内容无效，无法在线预览");
        }
        if (resource.fileSize() > properties.getMaxSourceBytes()) {
            throw new BusinessException(ErrorCode.PREVIEW_SOURCE_TOO_LARGE,
                    "资源文件超出预览大小限制（最大 " + properties.getMaxSourceBytes() + " 字节），请下载原文件");
        }
    }

    private void validateSourceContent(Path path, String extension) {
        try {
            fileStore.validateContent(path, extension);
        } catch (BusinessException | IllegalStateException exception) {
            log.warn("Preview source validation failed resourcePathExtension={} reason={}",
                    extension, exception.getMessage());
            throw new BusinessException(ErrorCode.PREVIEW_SOURCE_INVALID,
                    "资源文件内容无效或已损坏，无法预览");
        }
    }

    private String cacheKey(ResourceData resource, String extension) {
        String material = resource.id() + "|" + resource.sha256() + "|" + extension
                + "|" + converter.converterId() + "|" + CACHE_SCHEMA_VERSION;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(material.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", exception);
        }
    }

    private static String normalizedExtension(ResourceData resource) {
        String extension = resource.extension();
        return extension == null ? "" : extension.trim().toLowerCase(Locale.ROOT);
    }

    private static ResourcePreviewData descriptor(ResourceData resource, PreviewRenderMode renderMode,
                                                   PreviewStatus status, PreviewJob.PreviewSnapshot snapshot) {
        String errorCode = null;
        String message = null;
        boolean retryable = false;
        if (status == PreviewStatus.FAILED && snapshot != null) {
            errorCode = snapshot.errorCode();
            message = snapshot.message();
            retryable = snapshot.retryable();
        }
        return new ResourcePreviewData(
                resource.id(),
                resource.fileName(),
                normalizedExtension(resource),
                renderMode,
                status,
                errorCode,
                message,
                retryable);
    }

    /**
     * 开始预览的结果：data 为当前状态描述，accepted 表示已进入/仍在转换队列（HTTP 202）。
     */
    public record PreviewStart(ResourcePreviewData data, boolean accepted) {
    }

    /**
     * 预览内容：contentType、文件路径、大小与 Content-Disposition 内联文件名。
     */
    public record PreviewContent(String contentType, Path path, long size, String dispositionFileName) {
    }
}
