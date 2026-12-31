package com.jeevantech.payroll.service.storage;

import com.jeevantech.payroll.exception.FileUploadException;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.http.Method;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final MinioClient minioClient;

    @Value("${app.storage.bucket}")
    private String bucketName;

    @Value("${app.storage.public-url-prefix}")
    private String publicUrlPrefix;

    @Value("${app.storage.presigned-url-expiry-seconds:900}")
    private int presignedUrlExpirySeconds;

    @PostConstruct
    public void ensureBucketExists() {
        try {
            boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!found) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("Created bucket: {}", bucketName);
            }
        } catch (Exception e) {
            log.warn("Could not verify/create bucket '{}': {}. Uploads may fail until bucket exists.", bucketName, e.getMessage());
        }
    }

    /**
     * Uploads the file and returns the object key (folder/uuid.ext), not a URL.
     * Callers must persist this key and go through {@link #toPresignedUrl(String)}
     * to hand a usable link back to a client.
     */
    public String uploadFile(MultipartFile file, String folder) {
        String originalName = file.getOriginalFilename();
        String extension = "";
        if (originalName != null && originalName.contains(".")) {
            extension = originalName.substring(originalName.lastIndexOf("."));
        }
        String objectName = folder + "/" + UUID.randomUUID() + extension;

        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .stream(file.getInputStream(), file.getSize(), -1)
                    .contentType(file.getContentType())
                    .build());

            log.info("File uploaded: {}", objectName);
            return objectName;
        } catch (Exception e) {
            log.error("Failed to upload file {}: {}", originalName, e.getMessage(), e);
            throw new FileUploadException("The file could not be uploaded. Please try again.");
        }
    }

    /**
     * Same contract as {@link #uploadFile(MultipartFile, String)} for content that
     * originates server-side (e.g. a generated report) rather than a user upload,
     * so callers aren't forced to wrap bytes in a fake MultipartFile.
     */
    public String uploadBytes(byte[] content, String contentType, String folder, String filename) {
        String objectName = folder + "/" + UUID.randomUUID() + "-" + filename;
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .stream(new java.io.ByteArrayInputStream(content), content.length, -1)
                    .contentType(contentType)
                    .build());

            log.info("File uploaded: {}", objectName);
            return objectName;
        } catch (Exception e) {
            log.error("Failed to upload generated file {}: {}", filename, e.getMessage(), e);
            throw new FileUploadException("The file could not be uploaded. Please try again.");
        }
    }

    /**
     * Reads an object's raw bytes. Needed by the report pipeline: Gotenberg
     * renders in its own container with no access to our storage, so images
     * that must appear in a PDF have to be fetched here and inlined as data
     * URIs (or shipped as multipart assets) rather than linked by URL.
     *
     * <p>Fails soft — returns null when the value is blank, unresolvable, the
     * object is missing, or it exceeds {@code maxBytes}. A missing photo or
     * attachment must degrade to a placeholder in the PDF, never break the
     * whole report. {@code maxBytes} guards against inlining something huge
     * into the HTML payload we hand Gotenberg.
     */
    public byte[] downloadBytes(String storedValue, long maxBytes) {
        String objectKey = resolveObjectKey(storedValue);
        if (objectKey == null) {
            return null;
        }

        try {
            StatObjectResponse stat = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectKey)
                    .build());
            if (stat.size() > maxBytes) {
                log.warn("Skipping download of {}: {} bytes exceeds cap of {}", objectKey, stat.size(), maxBytes);
                return null;
            }

            try (InputStream stream = minioClient.getObject(GetObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectKey)
                    .build())) {
                return stream.readAllBytes();
            }
        } catch (Exception e) {
            log.warn("Failed to download {}: {}", objectKey, e.getMessage());
            return null;
        }
    }

    /**
     * Content type recorded on the object at upload time, used to pick the
     * right {@code data:} URI prefix or to decide whether an attachment is an
     * image (inlineable) or a PDF (must be merged). Null if unresolvable.
     */
    public String probeContentType(String storedValue) {
        String objectKey = resolveObjectKey(storedValue);
        if (objectKey == null) {
            return null;
        }
        try {
            return minioClient.statObject(StatObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectKey)
                    .build()).contentType();
        } catch (Exception e) {
            log.warn("Failed to stat {}: {}", objectKey, e.getMessage());
            return null;
        }
    }

    public void deleteFile(String storedValue) {
        try {
            String objectName = resolveObjectKey(storedValue);
            if (objectName != null) {
                minioClient.removeObject(RemoveObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName)
                        .build());
                log.info("File deleted: {}", objectName);
            }
        } catch (Exception e) {
            log.warn("Failed to delete file {}: {}", storedValue, e.getMessage());
        }
    }

    /**
     * Turns a stored value (a bare object key for new rows, or a full legacy
     * public URL for rows written before this change) into a short-lived
     * presigned GET URL. Fails open — returns the original value unchanged
     * if it can't be resolved or signing fails, rather than breaking the
     * response over a stale/malformed link.
     */
    public String toPresignedUrl(String storedValue) {
        if (!StringUtils.hasText(storedValue)) {
            return storedValue;
        }

        String objectKey = resolveObjectKey(storedValue);
        if (objectKey == null) {
            return storedValue;
        }

        try {
            return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucketName)
                    .object(objectKey)
                    .expiry(presignedUrlExpirySeconds)
                    .build());
        } catch (Exception e) {
            log.warn("Failed to generate presigned URL for {}: {}", objectKey, e.getMessage());
            return storedValue;
        }
    }

    /**
     * Resolves a stored value to a bare object key. Handles bare keys, legacy
     * full public URLs, and previously-issued presigned URLs (which carry a
     * "?X-Amz-..." signature query string that must be stripped) — so this
     * also works when the caller hands back an expired presigned URL to be
     * refreshed. Returns null if the value doesn't match any of those shapes
     * (e.g. a URL from a different/unknown host).
     */
    public String toObjectKey(String storedValue) {
        return resolveObjectKey(storedValue);
    }

    private String resolveObjectKey(String storedValue) {
        if (!StringUtils.hasText(storedValue)) {
            return null;
        }
        if (!storedValue.startsWith("http://") && !storedValue.startsWith("https://")) {
            return withoutBucket(storedValue);
        }
        if (!storedValue.contains(publicUrlPrefix)) {
            return null;
        }
        String prefix = publicUrlPrefix.endsWith("/") ? publicUrlPrefix : publicUrlPrefix + "/";
        String remainder = storedValue.substring(storedValue.indexOf(prefix) + prefix.length());
        int queryIndex = remainder.indexOf('?');
        return withoutBucket(queryIndex >= 0 ? remainder.substring(0, queryIndex) : remainder);
    }

    /**
     * Some rows hold {@code bucket/folder/file}, left by a public URL prefix that stopped short of
     * the bucket. The client adds the bucket itself, so left in place it is asked for twice.
     */
    private String withoutBucket(String key) {
        String prefix = bucketName + "/";
        return key.startsWith(prefix) ? key.substring(prefix.length()) : key;
    }
}
