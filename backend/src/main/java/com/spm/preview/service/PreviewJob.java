package com.spm.preview.service;

import com.spm.preview.model.PreviewFailureCode;
import com.spm.preview.model.PreviewStatus;

import java.util.concurrent.Future;

/**
 * 单个预览转换任务的内存状态。只由提交线程与一个工作线程修改，读写通过对象锁保证可见性。
 */
final class PreviewJob {

    private final String cacheKey;
    private final long resourceId;
    private PreviewStatus status = PreviewStatus.QUEUED;
    private String errorCode;
    private String message;
    private boolean retryable;
    private int attempts;
    private Future<?> future;
    private boolean cancelled;

    PreviewJob(String cacheKey, long resourceId) {
        this.cacheKey = cacheKey;
        this.resourceId = resourceId;
    }

    String cacheKey() {
        return cacheKey;
    }

    long resourceId() {
        return resourceId;
    }

    synchronized boolean markConverting(int attempt) {
        if (cancelled) {
            return false;
        }
        this.status = PreviewStatus.CONVERTING;
        this.attempts = attempt;
        return true;
    }

    synchronized void markReady() {
        if (cancelled) {
            return;
        }
        this.status = PreviewStatus.READY;
        this.errorCode = null;
        this.message = null;
        this.retryable = false;
    }

    synchronized void markFailed(PreviewFailureCode code) {
        if (cancelled) {
            return;
        }
        this.status = PreviewStatus.FAILED;
        this.errorCode = code.name();
        this.message = code.getUserMessage();
        this.retryable = code.isRetryable();
    }

    synchronized void cancel() {
        this.cancelled = true;
    }

    synchronized boolean isCancelled() {
        return cancelled;
    }

    synchronized void setFuture(Future<?> future) {
        this.future = future;
    }

    synchronized Future<?> future() {
        return future;
    }

    synchronized PreviewSnapshot snapshot() {
        return new PreviewSnapshot(cacheKey, resourceId, status, errorCode, message, retryable, attempts);
    }

    record PreviewSnapshot(
            String cacheKey,
            long resourceId,
            PreviewStatus status,
            String errorCode,
            String message,
            boolean retryable,
            int attempts) {
    }
}
