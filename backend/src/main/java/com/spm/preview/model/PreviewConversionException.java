package com.spm.preview.model;

/**
 * 转换链路内部异常：携带稳定失败码与仅用于服务端日志的 detail。
 */
public class PreviewConversionException extends RuntimeException {

    private final PreviewFailureCode code;
    private final String detail;

    public PreviewConversionException(PreviewFailureCode code, String detail) {
        super(detail);
        this.code = code;
        this.detail = detail;
    }

    public PreviewConversionException(PreviewFailureCode code, String detail, Throwable cause) {
        super(detail, cause);
        this.code = code;
        this.detail = detail;
    }

    public PreviewFailureCode getCode() {
        return code;
    }

    public String getDetail() {
        return detail;
    }
}
