package com.jeevantech.payroll.service.storage;

import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Upload validation — the bytes must agree with the name")
class FileValidationServiceTest {

    private final FileValidationService service = new FileValidationService(10);

    private static byte[] withPadding(byte[] magic) {
        byte[] out = new byte[64];
        System.arraycopy(magic, 0, out, 0, magic.length);
        return out;
    }

    private static byte[] png() {
        return withPadding(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
    }

    private static byte[] jpeg() {
        return withPadding(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0});
    }

    private static byte[] pdf() {
        return withPadding("%PDF-1.7".getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] webp() {
        byte[] out = withPadding("RIFF".getBytes(StandardCharsets.US_ASCII));
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, out, 8, 4);
        return out;
    }

    private static byte[] docx() {
        return withPadding(new byte[]{'P', 'K', 0x03, 0x04});
    }

    private static byte[] doc() {
        return withPadding(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0});
    }

    @Test
    @DisplayName("genuine files pass on both profiles")
    void genuineFilesPass() {
        assertEquals("png", service.validate(
                new MockMultipartFile("file", "photo.png", "image/png", png()),
                FileValidationService.Profile.IMAGE_OR_PDF));
        assertEquals("pdf", service.validate(
                new MockMultipartFile("file", "cert.pdf", "application/pdf", pdf()),
                FileValidationService.Profile.DOCUMENT));
        assertEquals("docx", service.validate(
                new MockMultipartFile("file", "letter.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docx()),
                FileValidationService.Profile.DOCUMENT));
        assertEquals("doc", service.validate(
                new MockMultipartFile("file", "letter.doc", "application/msword", doc()),
                FileValidationService.Profile.IMAGE_OR_PDF));
        assertEquals("jpeg", service.validate(
                new MockMultipartFile("file", "scan.jpeg", "image/jpeg", jpeg()),
                FileValidationService.Profile.DOCUMENT));
        assertEquals("webp", service.validate(
                new MockMultipartFile("file", "pic.webp", "image/webp", webp()),
                FileValidationService.Profile.IMAGE_OR_PDF));
    }

    @Test
    @DisplayName("a forged Content-Type does not get an HTML payload stored as an image")
    void forgedContentTypeIsRejected() {
        // This is the attack the old content-type-only check allowed: the header claims PNG,
        // the extension claims PNG, but the bytes are HTML. Stored and re-served from the
        // storage origin it becomes XSS against every HR user who opens it.
        MockMultipartFile hostile = new MockMultipartFile("file", "photo.png", "image/png",
                "<html><script>alert(document.cookie)</script></html>".getBytes(StandardCharsets.UTF_8));

        ValidationException ex = assertThrows(ValidationException.class,
                () -> service.validate(hostile, FileValidationService.Profile.IMAGE_OR_PDF));
        assertTrue(ex.getMessage().toLowerCase().contains("unrecognised")
                || ex.getMessage().toLowerCase().contains("does not match"));
    }

    @Test
    @DisplayName("real bytes under a lying extension are rejected")
    void extensionMustMatchContent() {
        MockMultipartFile pdfNamedPng =
                new MockMultipartFile("file", "invoice.png", "image/png", pdf());

        ValidationException ex = assertThrows(ValidationException.class,
                () -> service.validate(pdfNamedPng, FileValidationService.Profile.IMAGE_OR_PDF));
        assertTrue(ex.getMessage().contains("does not match"));
    }

    @Test
    @DisplayName("profiles differ: webp is fine for a photo, not for a certificate")
    void profilesEnforceDifferentAllowlists() {
        MockMultipartFile file = new MockMultipartFile("file", "pic.webp", "image/webp", webp());

        assertDoesNotThrow(() -> service.validate(file, FileValidationService.Profile.IMAGE_OR_PDF));
        assertThrows(ValidationException.class,
                () -> service.validate(file, FileValidationService.Profile.DOCUMENT));
    }

    @Test
    @DisplayName("oversized, empty and extension-less uploads are rejected")
    void sizeAndNameGuards() {
        FileValidationService tiny = new FileValidationService(0); // 0 MB — everything is too big
        assertThrows(ValidationException.class, () -> tiny.validate(
                new MockMultipartFile("file", "photo.png", "image/png", png()),
                FileValidationService.Profile.IMAGE_OR_PDF));

        assertThrows(ValidationException.class, () -> service.validate(
                new MockMultipartFile("file", "photo.png", "image/png", new byte[0]),
                FileValidationService.Profile.IMAGE_OR_PDF));

        assertThrows(ValidationException.class, () -> service.validate(
                new MockMultipartFile("file", "noextension", "image/png", png()),
                FileValidationService.Profile.IMAGE_OR_PDF));
    }
}
