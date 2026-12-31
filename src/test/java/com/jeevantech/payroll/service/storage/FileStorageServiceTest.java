package com.jeevantech.payroll.service.storage;

import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the store-key / presigned-URL behavior added to FileStorageService:
 * uploadFile() returning a bare key, toPresignedUrl() resolving bare keys,
 * legacy full public URLs, and previously-issued (possibly expired) presigned
 * URLs back to a fresh signed link, and failing open on error.
 */
@ExtendWith(MockitoExtension.class)
class FileStorageServiceTest {

    private static final String BUCKET = "payrollbeta";
    private static final String PUBLIC_URL_PREFIX = "http://storage.example.com/payrollbeta";

    @Mock
    private MinioClient minioClient;

    @InjectMocks
    private FileStorageService fileStorageService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(fileStorageService, "bucketName", BUCKET);
        ReflectionTestUtils.setField(fileStorageService, "publicUrlPrefix", PUBLIC_URL_PREFIX);
        ReflectionTestUtils.setField(fileStorageService, "presignedUrlExpirySeconds", 900);
    }

    // ==================== uploadFile ====================

    @Test
    void uploadFile_returnsBareObjectKey_notAUrl() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "photo.jpg", "image/jpeg", "content".getBytes());

        String objectKey = fileStorageService.uploadFile(file, "employee-photos");

        assertTrue(objectKey.matches(
                "^employee-photos/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$"),
                "Expected a bare 'folder/uuid.ext' key but got: " + objectKey);
        assertTrue(!objectKey.startsWith("http"), "uploadFile must not return a URL");

        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(captor.capture());
        assertEquals(BUCKET, captor.getValue().bucket());
        assertEquals(objectKey, captor.getValue().object());
    }

    @Test
    void toObjectKey_dropsABucketNameStoredInFrontOfTheKey() {
        assertEquals("employee-photos/a.jpg", fileStorageService.toObjectKey(BUCKET + "/employee-photos/a.jpg"));
        assertEquals("employee-photos/a.jpg", fileStorageService.toObjectKey("employee-photos/a.jpg"));
        assertEquals("employee-photos/a.jpg",
                fileStorageService.toObjectKey(PUBLIC_URL_PREFIX + "/employee-photos/a.jpg?X-Amz-Signature=x"));
    }

    // ==================== toPresignedUrl ====================

    @Test
    void toPresignedUrl_passesThroughNullAndBlank_withoutCallingMinio() throws Exception {
        assertNull(fileStorageService.toPresignedUrl(null));
        assertEquals("", fileStorageService.toPresignedUrl(""));
        assertEquals("   ", fileStorageService.toPresignedUrl("   "));

        verify(minioClient, never()).getPresignedObjectUrl(any());
    }

    @Test
    void toPresignedUrl_signsBareObjectKey() throws Exception {
        String key = "employee-photos/abc-123.jpg";
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenReturn("https://signed.example.com/fresh-link");

        String result = fileStorageService.toPresignedUrl(key);

        assertEquals("https://signed.example.com/fresh-link", result);

        ArgumentCaptor<GetPresignedObjectUrlArgs> captor = ArgumentCaptor.forClass(GetPresignedObjectUrlArgs.class);
        verify(minioClient).getPresignedObjectUrl(captor.capture());
        assertEquals(Method.GET, captor.getValue().method());
        assertEquals(BUCKET, captor.getValue().bucket());
        assertEquals(key, captor.getValue().object());
        assertEquals(900, captor.getValue().expiry());
    }

    @Test
    void toPresignedUrl_resolvesLegacyPublicUrl_toItsObjectKey() throws Exception {
        String key = "employee-photos/abc-123.jpg";
        String legacyUrl = PUBLIC_URL_PREFIX + "/" + key;
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenReturn("https://signed.example.com/fresh-link");

        fileStorageService.toPresignedUrl(legacyUrl);

        ArgumentCaptor<GetPresignedObjectUrlArgs> captor = ArgumentCaptor.forClass(GetPresignedObjectUrlArgs.class);
        verify(minioClient).getPresignedObjectUrl(captor.capture());
        assertEquals(key, captor.getValue().object());
    }

    @Test
    void toPresignedUrl_resolvesExpiredPresignedUrl_strippingQueryString_toItsObjectKey() throws Exception {
        // Simulates the UI handing back a previously issued (now expired) presigned URL
        // via the refresh endpoint — the "?X-Amz-..." signature must be stripped so we
        // re-sign the underlying object key, not the stale query string.
        String key = "employee-photos/abc-123.jpg";
        String expiredPresignedUrl = PUBLIC_URL_PREFIX + "/" + key
                + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Signature=deadbeef&X-Amz-Expires=900";
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenReturn("https://signed.example.com/fresh-link");

        String result = fileStorageService.toPresignedUrl(expiredPresignedUrl);

        assertEquals("https://signed.example.com/fresh-link", result);
        ArgumentCaptor<GetPresignedObjectUrlArgs> captor = ArgumentCaptor.forClass(GetPresignedObjectUrlArgs.class);
        verify(minioClient).getPresignedObjectUrl(captor.capture());
        assertEquals(key, captor.getValue().object());
    }

    @Test
    void toPresignedUrl_returnsOriginalValue_whenUrlDoesNotMatchKnownPrefix() throws Exception {
        String unrelatedUrl = "https://unrelated-host.example.com/some/key.jpg";

        String result = fileStorageService.toPresignedUrl(unrelatedUrl);

        assertEquals(unrelatedUrl, result);
        verify(minioClient, never()).getPresignedObjectUrl(any());
    }

    @Test
    void toPresignedUrl_failsOpen_returningOriginalValue_whenSigningThrows() throws Exception {
        String key = "employee-photos/abc-123.jpg";
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenThrow(new IOException("storage endpoint unreachable"));

        String result = fileStorageService.toPresignedUrl(key);

        assertEquals(key, result);
    }

    // ==================== deleteFile ====================

    @Test
    void deleteFile_removesResolvedObjectKey_givenABareKey() throws Exception {
        String key = "employee-photos/abc-123.jpg";

        fileStorageService.deleteFile(key);

        ArgumentCaptor<RemoveObjectArgs> captor = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minioClient).removeObject(captor.capture());
        assertEquals(BUCKET, captor.getValue().bucket());
        assertEquals(key, captor.getValue().object());
    }

    @Test
    void deleteFile_removesResolvedObjectKey_givenALegacyPublicUrl() throws Exception {
        String key = "employee-photos/abc-123.jpg";

        fileStorageService.deleteFile(PUBLIC_URL_PREFIX + "/" + key);

        ArgumentCaptor<RemoveObjectArgs> captor = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minioClient).removeObject(captor.capture());
        assertEquals(key, captor.getValue().object());
    }

    @Test
    void deleteFile_doesNothing_whenValueIsNull() throws Exception {
        fileStorageService.deleteFile(null);

        verify(minioClient, never()).removeObject(any());
    }
}
