package com.spm.preview.service;

import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PDF 产物结构校验单元测试：不依赖 LibreOffice，全部使用构造的最小 PDF 字节。
 */
class PdfOutputValidatorTest {

    private final PdfOutputValidator validator = new PdfOutputValidator();

    @TempDir
    Path tempDir;

    @Test
    void acceptsMinimalStructurallyValidPdfWithPages() throws Exception {
        Path pdf = write("valid.pdf", validPdf(3));

        validator.validate(pdf, 1024 * 1024, 500);

        assertThat(pdf).exists();
    }

    @Test
    void pageCountIgnoresPagesTreeNodes() throws Exception {
        Path pdf = write("pages-tree.pdf", validPdf(2));
        String text = Files.readString(pdf, StandardCharsets.ISO_8859_1);
        assertThat(text).contains("/Type /Pages");
        validator.validate(pdf, 1024 * 1024, 2);
    }

    @Test
    void rejectsMissingFile() {
        assertInvalid(tempDir.resolve("not-there.pdf"), 1024 * 1024, 500, "不存在");
    }

    @Test
    void rejectsEmptyAndNonPdfContent() throws Exception {
        Path empty = write("empty.pdf", new byte[0]);
        assertInvalid(empty, 1024 * 1024, 500, "为空");

        Path text = write("plain.pdf", "this is not a pdf at all".getBytes(StandardCharsets.UTF_8));
        assertInvalid(text, 1024 * 1024, 500, "文件头");
    }

    @Test
    void rejectsPdfWithoutEofTrailerOrWithTrailingGarbage() throws Exception {
        byte[] valid = validPdf(1);
        byte[] truncated = java.util.Arrays.copyOf(valid, valid.length - 8);
        assertInvalid(write("truncated.pdf", truncated), 1024 * 1024, 500, "%%EOF");

        ByteArrayOutputStream trailing = new ByteArrayOutputStream();
        trailing.write(valid);
        trailing.write("garbage-after-eof".getBytes(StandardCharsets.ISO_8859_1));
        assertInvalid(write("trailing.pdf", trailing.toByteArray()), 1024 * 1024, 500, "异常附加数据");
    }

    @Test
    void rejectsPdfWithoutStartXref() throws Exception {
        byte[] valid = validPdf(1);
        String withoutStartXref = new String(valid, StandardCharsets.ISO_8859_1)
                .replace("startxref", "startxrXf");
        assertInvalid(write("no-startxref.pdf", withoutStartXref.getBytes(StandardCharsets.ISO_8859_1)),
                1024 * 1024, 500, "startxref");
    }

    @Test
    void rejectsPdfWithoutAnyPageObject() throws Exception {
        byte[] valid = validPdf(1);
        String noPages = new String(valid, StandardCharsets.ISO_8859_1)
                .replace("/Type /Page ", "/Type /Catalog ");
        assertInvalid(write("no-pages.pdf", noPages.getBytes(StandardCharsets.ISO_8859_1)),
                1024 * 1024, 500, "页");
    }

    @Test
    void rejectsPdfExceedingConfiguredPageLimit() throws Exception {
        Path pdf = write("too-many-pages.pdf", validPdf(4));

        assertInvalid(pdf, 1024 * 1024, 3, "3");
    }

    @Test
    void rejectsPdfExceedingConfiguredSizeLimit() throws Exception {
        Path pdf = write("too-large.pdf", validPdf(1));

        assertInvalid(pdf, 32, 500, "大小");
    }

    private void assertInvalid(Path pdf, long maxBytes, int maxPages, String detailFragment) {
        assertThatThrownBy(() -> validator.validate(pdf, maxBytes, maxPages))
                .isInstanceOf(PreviewConversionException.class)
                .satisfies(error -> {
                    PreviewConversionException conversionException = (PreviewConversionException) error;
                    assertThat(conversionException.getCode()).isEqualTo(PreviewFailureCode.PREVIEW_OUTPUT_INVALID);
                    assertThat(conversionException.getDetail()).contains(detailFragment);
                });
    }

    private Path write(String name, byte[] content) throws IOException {
        Path path = tempDir.resolve(name);
        Files.write(path, content);
        return path;
    }

    static byte[] validPdf(int pages) {
        StringBuilder builder = new StringBuilder();
        builder.append("%PDF-1.4\n");
        builder.append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        builder.append("2 0 obj\n<< /Type /Pages /Kids [");
        for (int index = 0; index < pages; index++) {
            if (index > 0) {
                builder.append(' ');
            }
            builder.append(3 + index).append(" 0 R");
        }
        builder.append("] /Count ").append(pages).append(" >>\nendobj\n");
        for (int index = 0; index < pages; index++) {
            builder.append(3 + index).append(" 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>\nendobj\n");
        }
        builder.append("trailer\n<< /Root 1 0 R /Size ").append(3 + pages).append(" >>\n");
        builder.append("startxref\n0\n%%EOF\n");
        return builder.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
}
