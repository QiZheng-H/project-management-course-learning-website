package com.spm.preview.service;

import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * 转换后 PDF 的独立校验：文件头/结束标记、startxref、大小与页数。
 *
 * <p>LibreOffice 对空文件、损坏文件或伪装后缀也可能退出 0 并写出空白/异常 PDF，
 * 因此不能只信任退出码；此处拒绝非 PDF、截断、无页面、超限或带异常尾部数据的产物。
 * 注意：源文档本身合法但内容为空时，转换得到的 1 页空白 PDF 属于合法输出（限制见文档）。</p>
 */
@Component
public class PdfOutputValidator {

    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] EOF_MARKER = "%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] STARTXREF = "startxref".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] TYPE_TOKEN = "/Type".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PAGE_TOKEN = "/Page".getBytes(StandardCharsets.US_ASCII);

    public void validate(Path pdf, long maxBytes, int maxPages) {
        if (pdf == null) {
            throw invalid("转换器未返回 PDF 文件");
        }
        try {
            if (!Files.isRegularFile(pdf, LinkOption.NOFOLLOW_LINKS)) {
                throw invalid("转换输出不存在或不是常规文件");
            }
            long size = Files.size(pdf);
            if (size <= 0) {
                throw invalid("转换输出为空文件");
            }
            if (size > maxBytes) {
                throw invalid("转换输出超过大小限制: " + size + " > " + maxBytes);
            }
            if (size > Integer.MAX_VALUE) {
                throw invalid("转换输出过大，无法校验: " + size);
            }
            byte[] bytes = Files.readAllBytes(pdf);
            if (bytes.length < PDF_HEADER.length + EOF_MARKER.length || !matchesAt(bytes, 0, PDF_HEADER)) {
                throw invalid("转换输出缺少 %PDF- 文件头");
            }
            int lastEof = lastIndexOf(bytes, EOF_MARKER);
            if (lastEof < 0) {
                throw invalid("转换输出缺少 %%EOF 结束标记");
            }
            for (int i = lastEof + EOF_MARKER.length; i < bytes.length; i++) {
                if (!isPdfWhitespace(bytes[i])) {
                    throw invalid("PDF 结束标记后存在异常附加数据");
                }
            }
            if (indexOf(bytes, STARTXREF) < 0) {
                throw invalid("PDF 缺少 startxref 交叉引用表标记");
            }
            int pageCount = countPages(bytes);
            if (pageCount < 1) {
                throw invalid("PDF 未包含任何页面");
            }
            if (pageCount > maxPages) {
                throw invalid("PDF 页数超过限制: " + pageCount + " > " + maxPages);
            }
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                    "无法读取转换输出: " + exception.getMessage(), exception);
        }
    }

    private static PreviewConversionException invalid(String detail) {
        return new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID, detail);
    }

    /**
     * 统计 PDF 页面对象：匹配空白/分隔符包围的 /Type /Page（排除 /Type /Pages）。
     * 对 LibreOffice 未压缩对象流的输出准确；对压缩对象流的文档可能低估页数，但不会放行 0 页产物。
     */
    static int countPages(byte[] bytes) {
        int count = 0;
        int i = 0;
        while (i <= bytes.length - TYPE_TOKEN.length) {
            if (matchesAt(bytes, i, TYPE_TOKEN)) {
                int j = i + TYPE_TOKEN.length;
                while (j < bytes.length && isPdfWhitespace(bytes[j])) {
                    j++;
                }
                if (j <= bytes.length - PAGE_TOKEN.length && matchesAt(bytes, j, PAGE_TOKEN)) {
                    int k = j + PAGE_TOKEN.length;
                    if (k >= bytes.length || !isPdfNameChar(bytes[k])) {
                        count++;
                    }
                }
                i = Math.max(i + 1, j);
            } else {
                i++;
            }
        }
        return count;
    }

    private static boolean matchesAt(byte[] bytes, int offset, byte[] token) {
        if (offset < 0 || offset + token.length > bytes.length) {
            return false;
        }
        for (int i = 0; i < token.length; i++) {
            if (bytes[offset + i] != token[i]) {
                return false;
            }
        }
        return true;
    }

    private static int indexOf(byte[] bytes, byte[] token) {
        int limit = bytes.length - token.length;
        for (int i = 0; i <= limit; i++) {
            if (matchesAt(bytes, i, token)) {
                return i;
            }
        }
        return -1;
    }

    private static int lastIndexOf(byte[] bytes, byte[] token) {
        for (int i = bytes.length - token.length; i >= 0; i--) {
            if (matchesAt(bytes, i, token)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isPdfWhitespace(byte value) {
        return value == 0x00 || value == 0x09 || value == 0x0A || value == 0x0C
                || value == 0x0D || value == 0x20;
    }

    private static boolean isPdfNameChar(byte value) {
        return switch (value) {
            case '(', ')', '<', '>', '[', ']', '{', '}', '/', '%' -> false;
            default -> !isPdfWhitespace(value);
        };
    }
}
