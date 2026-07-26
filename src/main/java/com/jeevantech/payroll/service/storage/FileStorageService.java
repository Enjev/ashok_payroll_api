package com.jeevantech.payroll.service.storage;

import com.jeevantech.payroll.exception.FileUploadException;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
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

            String fileUrl = publicUrlPrefix + "/" + objectName;
            log.info("File uploaded: {} -> {}", objectName, fileUrl);
            return fileUrl;
        } catch (Exception e) {
            log.error("Failed to upload file {}: {}", originalName, e.getMessage());
            throw new FileUploadException("Failed to upload file: " + e.getMessage());
        }
    }

    public void deleteFile(String fileUrl) {
        try {
            String objectName = extractObjectName(fileUrl);
            if (objectName != null) {
                minioClient.removeObject(RemoveObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName)
                        .build());
                log.info("File deleted: {}", objectName);
            }
        } catch (Exception e) {
            log.warn("Failed to delete file {}: {}", fileUrl, e.getMessage());
        }
    }

    private String extractObjectName(String fileUrl) {
        if (fileUrl == null || !fileUrl.contains(publicUrlPrefix)) {
            return null;
        }
        String prefix = publicUrlPrefix;
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }
        return fileUrl.substring(prefix.length());
    }
}
