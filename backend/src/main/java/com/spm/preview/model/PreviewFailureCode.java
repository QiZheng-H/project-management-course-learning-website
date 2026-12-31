package com.spm.preview.model;

/**
 * 转换任务失败时的稳定错误码（出现在预览状态数据的 errorCode 字段中）。
 *
 * <p>message 仅提供面向用户的安全提示，不包含本机路径、命令行或转换器 stderr 等内部细节；
 * 内部细节只写入服务端日志。</p>
 */
public enum PreviewFailureCode {
    PREVIEW_TIMEOUT(true, "文档转换超时，请稍后重试或下载原文件"),
    PREVIEW_CONVERTER_FAILED(true, "文档转换失败，请稍后重试或下载原文件"),
    PREVIEW_OUTPUT_INVALID(false, "转换结果校验未通过，无法在线预览，请下载原文件"),
    PREVIEW_OUTPUT_UNAVAILABLE(true, "预览文件暂不可用，请稍后重试或下载原文件"),
    PREVIEW_CONVERTER_UNAVAILABLE(false, "预览转换服务暂不可用，请下载原文件"),
    PREVIEW_SOURCE_INVALID(false, "资源文件内容无效，无法在线预览，请下载原文件");

    private final boolean retryable;
    private final String userMessage;

    PreviewFailureCode(boolean retryable, String userMessage) {
        this.retryable = retryable;
        this.userMessage = userMessage;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public String getUserMessage() {
        return userMessage;
    }
}
