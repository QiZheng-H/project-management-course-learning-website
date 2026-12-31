package com.spm.preview;

import com.spm.preview.converter.OfficePreviewConverter;
import com.spm.preview.model.PreviewConversionException;
import com.spm.preview.model.PreviewFailureCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试用可编程 Office 预览转换器：不依赖 LibreOffice，覆盖成功、失败、重试、阻塞与超时路径。
 */
public class FakeOfficePreviewConverter implements OfficePreviewConverter {

    public enum Mode {
        VALID,
        INVALID_OUTPUT,
        FAIL_NON_RETRYABLE,
        FAIL_RETRYABLE,
        RETRY_THEN_VALID,
        UNAVAILABLE,
        BLOCK,
        HANG
    }

    private final AtomicInteger calls = new AtomicInteger();
    private volatile Mode mode = Mode.VALID;
    private volatile CountDownLatch entered = new CountDownLatch(0);
    private volatile CountDownLatch release = new CountDownLatch(0);
    private volatile Duration gateTimeout = Duration.ofSeconds(15);
    private volatile int validPages = 3;

    public void reset() {
        calls.set(0);
        mode = Mode.VALID;
        entered = new CountDownLatch(0);
        release = new CountDownLatch(0);
        gateTimeout = Duration.ofSeconds(15);
        validPages = 3;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public void setValidPages(int validPages) {
        this.validPages = validPages;
    }

    public void armGate() {
        entered = new CountDownLatch(1);
        release = new CountDownLatch(1);
    }

    public boolean awaitEntered(long millis) throws InterruptedException {
        return entered.await(millis, TimeUnit.MILLISECONDS);
    }

    public void releaseGate() {
        release.countDown();
    }

    public int calls() {
        return calls.get();
    }

    @Override
    public String converterId() {
        return "fake-office-1";
    }

    @Override
    public boolean isAvailable() {
        return mode != Mode.UNAVAILABLE;
    }

    @Override
    public Path convert(Path sourceFile, String sourceExtension, Path attemptDirectory, Duration timeout) {
        int call = calls.incrementAndGet();
        Mode current = mode;
        try {
            if (current == Mode.UNAVAILABLE) {
                throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_UNAVAILABLE,
                        "fake converter unavailable");
            }
            if (current == Mode.FAIL_NON_RETRYABLE) {
                throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_INVALID,
                        "fake converter produced corrupted output");
            }
            if (current == Mode.FAIL_RETRYABLE || (current == Mode.RETRY_THEN_VALID && call == 1)) {
                throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_FAILED,
                        "fake transient converter failure on call " + call);
            }
            if (current == Mode.BLOCK) {
                entered.countDown();
                if (!release.await(gateTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new PreviewConversionException(PreviewFailureCode.PREVIEW_TIMEOUT,
                            "fake converter gate timed out");
                }
            }
            if (current == Mode.HANG) {
                try {
                    Thread.sleep(timeout.toMillis() + 150L);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_FAILED,
                            "fake converter interrupted");
                }
                throw new PreviewConversionException(PreviewFailureCode.PREVIEW_TIMEOUT,
                        "fake converter exceeded timeout " + timeout);
            }
            Path outDirectory = Files.createDirectories(attemptDirectory.resolve("out"));
            Path output = outDirectory.resolve("preview.pdf");
            if (current == Mode.INVALID_OUTPUT) {
                Files.writeString(output, "this is not a pdf", StandardCharsets.UTF_8);
                return output;
            }
            Files.write(output, validPdf(validPages));
            return output;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_CONVERTER_FAILED,
                    "fake converter interrupted", exception);
        } catch (IOException exception) {
            throw new PreviewConversionException(PreviewFailureCode.PREVIEW_OUTPUT_UNAVAILABLE,
                    "fake converter io failure: " + exception.getMessage(), exception);
        }
    }

    /**
     * 生成一个仅用于结构校验的最小 PDF：包含 %PDF 头、startxref、%%EOF 与 N 个 /Type /Page 对象。
     */
    public static byte[] validPdf(int pages) {
        StringBuilder builder = new StringBuilder();
        builder.append("%PDF-1.4\n");
        builder.append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        builder.append("2 0 obj\n<< /Type /Pages /Kids [] /Count ").append(pages).append(" >>\nendobj\n");
        for (int index = 0; index < pages; index++) {
            builder.append(3 + index).append(" 0 obj\n<< /Type /Page /Parent 2 0 R >>\nendobj\n");
        }
        builder.append("xref\n0 1\n0000000000 65535 f \n");
        builder.append("trailer\n<< /Size 1 /Root 1 0 R >>\nstartxref\n0\n%%EOF\n");
        return builder.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
}
