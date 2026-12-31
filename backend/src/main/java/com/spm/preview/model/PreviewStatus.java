package com.spm.preview.model;

/**
 * 预览转换任务状态。Markdown 资源无需转换，始终直接为 READY。
 */
public enum PreviewStatus {
    NOT_STARTED,
    QUEUED,
    CONVERTING,
    READY,
    FAILED
}
