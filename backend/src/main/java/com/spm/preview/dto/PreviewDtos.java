package com.spm.preview.dto;

import com.spm.preview.model.PreviewRenderMode;
import com.spm.preview.model.PreviewStatus;

/**
 * 1.3.4 在线预览接口的响应数据结构。
 */
public final class PreviewDtos {

    private PreviewDtos() {
    }

    /**
     * 预览状态描述。FAILED 时 errorCode/message/retryable 有值，其余状态为空/false。
     */
    public record ResourcePreviewData(
            Long resourceId,
            String fileName,
            String extension,
            PreviewRenderMode renderMode,
            PreviewStatus status,
            String errorCode,
            String message,
            boolean retryable) {
    }
}
