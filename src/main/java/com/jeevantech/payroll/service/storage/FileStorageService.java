package com.jeevantech.payroll.service.storage;

import com.jeevantech.payroll.exception.FileUploadException;
import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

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
            log.error("Failed to upload file {}: {}", originalName, e.getMessage());
            throw new FileUploadException("Failed to upload file: " + e.getMessage());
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
            log.error("Failed to upload generated file {}: {}", filename, e.getMessage());
            throw new FileUploadException("Failed to upload file: " + e.getMessage());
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
    private String resolveObjectKey(String storedValue) {
        if (!StringUtils.hasText(storedValue)) {
            return null;
        }
        if (!storedValue.startsWith("http://") && !storedValue.startsWith("https://")) {
            return storedValue;
        }
        if (!storedValue.contains(publicUrlPrefix)) {
            return null;
        }
        String prefix = publicUrlPrefix.endsWith("/") ? publicUrlPrefix : publicUrlPrefix + "/";
        String remainder = storedValue.substring(storedValue.indexOf(prefix) + prefix.length());
        int queryIndex = remainder.indexOf('?');
        return queryIndex >= 0 ? remainder.substring(0, queryIndex) : remainder;
    }
}
