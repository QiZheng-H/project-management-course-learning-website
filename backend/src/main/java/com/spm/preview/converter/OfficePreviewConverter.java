package com.spm.preview.converter;

import com.spm.preview.model.PreviewConversionException;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Office 文档（.docx/.pptx）转 PDF 的转换器抽象。
 *
 * <p>实现只负责在给定的一次性尝试目录内产出原始 PDF 并报告退出/超时/启动错误；
 * 输出 PDF 的结构、页数与大小校验由 {@code PdfOutputValidator} 在服务层统一完成。</p>
 */
public interface OfficePreviewConverter {

    /**
     * 转换器标识（实现名 + 版本），参与预览缓存键；升级转换器或字体环境后应变化以失效旧缓存。
     */
    String converterId();

    /**
     * 当前运行环境是否具备可用的转换器可执行文件。不启动进程，供请求线程快速失败为 503。
     */
    boolean isAvailable();

    /**
     * 同步执行一次转换（由有界后台线程池调用，禁止在 Web 请求线程直接调用）。
     *
     * @param sourceFile       已校验的源文件
     * @param sourceExtension  小写扩展名，仅支持 .docx/.pptx
     * @param attemptDirectory 本次尝试独占的临时目录（位于配置的 workRoot 下）
     * @param timeout          单次转换超时
     * @return attemptDirectory 内生成的原始 PDF 路径
     * @throws PreviewConversionException 超时、启动失败、非零退出或输出缺失等
     */
    Path convert(Path sourceFile, String sourceExtension, Path attemptDirectory, Duration timeout)
            throws PreviewConversionException;
}
