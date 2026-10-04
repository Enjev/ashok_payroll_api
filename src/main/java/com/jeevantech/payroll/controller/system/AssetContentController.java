package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.security.DocumentAccessGuard;
import com.jeevantech.payroll.service.storage.FileStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Streams stored images and documents over the API's own origin.
 *
 * <p>Exists because a presigned storage URL is unusable from the browser on this
 * deployment: storage answers on plain http, the app is served over https, and Chrome
 * upgrades the request to https before it leaves — where the storage host's certificate
 * fails validation (ERR_CERT_AUTHORITY_INVALID). Every {@code <img>} pointed at a
 * presigned URL therefore failed silently, which is why employee photos rendered as
 * empty avatars. Refreshing the signature could never help: the replacement URL has the
 * same scheme and the same host.
 *
 * <p>Deliberately NOT under {@code /api/v1/files/**} — that prefix is permitAll in
 * {@code SecurityConfig}, and a public route that streams any object by key would let
 * anyone who guesses a key read scanned Aadhaar cards and bank passbooks. Under
 * {@code /api/v1/assets} it falls to {@code anyRequest().authenticated()} instead.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/assets")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Assets", description = "Same-origin streaming of stored images and documents")
public class AssetContentController {

    /** Photos and scans; a KYC document PDF is the large end of what belongs here. */
    private static final long MAX_ASSET_BYTES = 25L * 1024 * 1024;

    private final FileStorageService fileStorageService;
    private final DocumentAccessGuard documentAccessGuard;

    /**
     * Returns the bytes of one stored object.
     *
     * @param key an object key, or any URL previously issued for it — the storage layer
     *            strips a public prefix and an expired {@code X-Amz-*} signature alike,
     *            so the caller can hand back whatever value it is holding without
     *            having to know which shape it is.
     */
    @GetMapping("/content")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_OWN', 'EMPLOYEE:UPDATE_OWN')")
    @Operation(summary = "Stream a stored asset",
            description = "Serves the object's bytes from the API origin, so the browser never "
                    + "has to reach the storage host directly.")
    public ResponseEntity<Resource> content(@RequestParam("key") String key, Authentication authentication) {
        // 403 unless the caller owns the file, holds an employee view permission covering its owner,
        // or the file is a shared asset (profile photo, company logo).
        documentAccessGuard.assertCanRead(authentication, key);
        byte[] bytes = fileStorageService.downloadBytes(key, MAX_ASSET_BYTES);
        if (bytes == null || bytes.length == 0) {
            return ResponseEntity.notFound().build();
        }

        String contentType = fileStorageService.probeContentType(key);
        MediaType mediaType;
        try {
            mediaType = contentType == null ? MediaType.APPLICATION_OCTET_STREAM
                    : MediaType.parseMediaType(contentType);
        } catch (Exception e) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }

        // private, not public: these are personal documents and must not be held by a
        // shared proxy. A short window still spares the round trip when the same photo
        // appears repeatedly on one screen, as it does on the employee list.
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(bytes.length)
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
                .body(new ByteArrayResource(bytes));
    }
}
