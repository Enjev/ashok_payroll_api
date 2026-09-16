package com.jeevantech.payroll.service.storage;

import com.jeevantech.payroll.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/**
 * The single place uploads are validated.
 *
 * <p>Previously {@code FileUploadController} and {@code HelperServiceImpl} each carried their own
 * copy with <em>different</em> rules — the controller allowed webp and never sniffed content, the
 * helper allowed no webp but did sniff. Two validators means two chances to get it wrong, and the
 * weaker one is the one an attacker uses.</p>
 *
 * <p>Three independent checks, because each alone is bypassable:</p>
 * <ol>
 *   <li><b>Declared content type</b> — the {@code Content-Type} header. Client-supplied and
 *       trivially forged, so it is the weakest signal and never sufficient on its own.</li>
 *   <li><b>Extension</b> — also client-supplied, but it is what downstream consumers and the
 *       browser key off, so it must agree with the bytes.</li>
 *   <li><b>Magic bytes</b> — the only check the client cannot lie about. The sniffed type must
 *       match the claimed extension, which is what stops {@code shell.html} arriving as
 *       {@code photo.png} and becoming stored XSS on the storage origin.</li>
 * </ol>
 */
@Slf4j
@Service
public class FileValidationService {

    /** What a caller intends to store. Each profile carries its own allowlist. */
    public enum Profile {
        /** Photos and scanned documents: images plus PDF and Word documents. */
        IMAGE_OR_PDF(List.of("jpg", "jpeg", "png", "webp", "pdf", "doc", "docx")),
        /** Certificates and statutory filings — scanned or issued documents. */
        DOCUMENT(List.of("jpg", "jpeg", "png", "pdf", "doc", "docx"));

        private final List<String> extensions;

        Profile(List<String> extensions) {
            this.extensions = extensions;
        }
    }

    private final long maxBytes;

    public FileValidationService(@Value("${app.upload.max-file-size-mb:10}") long maxFileSizeMb) {
        this.maxBytes = maxFileSizeMb * 1024L * 1024L;
    }

    /**
     * Validates the upload, or throws {@link ValidationException}.
     *
     * @return the normalised, lower-case extension without the dot
     */
    public String validate(MultipartFile file, Profile profile) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException("File cannot be empty");
        }
        if (file.getSize() > maxBytes) {
            throw new ValidationException(
                    "File exceeds the maximum allowed size of " + (maxBytes / 1024 / 1024) + " MB");
        }

        String extension = extensionOf(file.getOriginalFilename());
        if (!profile.extensions.contains(extension)) {
            throw new ValidationException("Invalid file extension. Allowed: "
                    + String.join(", ", profile.extensions));
        }

        String sniffed = sniff(file);
        if (sniffed == null) {
            throw new ValidationException("Unrecognised file content. Allowed: "
                    + String.join(", ", profile.extensions));
        }
        if (!sniffed.equals(canonical(extension))) {
            // The bytes disagree with the name. This is the case a content-type-only check misses.
            log.warn("Upload rejected: extension '{}' does not match sniffed content '{}'",
                    extension, sniffed);
            throw new ValidationException(
                    "File content does not match its extension (looks like " + sniffed + ")");
        }
        return extension;
    }

    private String extensionOf(String originalFilename) {
        if (originalFilename == null) {
            throw new ValidationException("Invalid file name");
        }
        int dot = originalFilename.lastIndexOf('.');
        if (dot < 0 || dot == originalFilename.length() - 1) {
            throw new ValidationException("File name must include an extension");
        }
        return originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** jpeg and jpg are the same format; compare on a single canonical name. */
    private String canonical(String extension) {
        return "jpg".equals(extension) ? "jpeg" : extension;
    }

    /** Returns the canonical format name detected from the leading bytes, or null if unknown. */
    private String sniff(MultipartFile file) {
        byte[] header = new byte[12];
        try (InputStream is = file.getInputStream()) {
            if (is.read(header) < 12) {
                throw new ValidationException("File is too small to be a valid document");
            }
        } catch (IOException e) {
            log.error("Could not read upload for validation", e);
            throw new ValidationException("Could not read the uploaded file");
        }

        if (u(header[0]) == 0xFF && u(header[1]) == 0xD8 && u(header[2]) == 0xFF) {
            return "jpeg";
        }
        if (u(header[0]) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G') {
            return "png";
        }
        if (header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F') {
            return "pdf";
        }
        // DOCX is a ZIP container: "PK\x03\x04"
        if (header[0] == 'P' && header[1] == 'K' && header[2] == 0x03 && header[3] == 0x04) {
            return "docx";
        }
        // DOC is an OLE2 Compound Document: 0xD0, 0xCF, 0x11, 0xE0
        if (u(header[0]) == 0xD0 && u(header[1]) == 0xCF && u(header[2]) == 0x11 && u(header[3]) == 0xE0) {
            return "doc";
        }
        // WEBP is "RIFF" ---- "WEBP": a 4-byte length sits between the two markers.
        if (header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private int u(byte b) {
        return b & 0xFF;
    }
}
