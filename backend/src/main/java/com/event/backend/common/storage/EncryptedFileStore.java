package com.event.backend.common.storage;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.MinioException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;

/** ที่เก็บไฟล์ที่มีข้อมูลส่วนบุคคล เนื้อไฟล์ใน MinIO ถูกเข้ารหัสเสมอ */
@Component
public class EncryptedFileStore extends MinioObjectStore {

    private final FileCipher fileCipher;

    public EncryptedFileStore(MinioClient minioClient, StorageProperties storageProperties, FileCipher fileCipher) {
        super(minioClient, storageProperties);
        this.fileCipher = fileCipher;
    }

    public void put(String key, byte[] content) {
        write(key, fileCipher.encrypt(content, key), "application/octet-stream");
    }

    public byte[] get(String key) {
        try (InputStream stream = minioClient.getObject(GetObjectArgs.builder()
                .bucket(storageProperties.bucketName())
                .object(key)
                .build())) {
            return fileCipher.decrypt(stream.readAllBytes(), key);
        } catch (ErrorResponseException failure) {
            if (isMissing(failure)) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบไฟล์ในที่เก็บ");
            }
            throw unreadable(key, failure);
        } catch (MinioException | IllegalStateException | IOException | GeneralSecurityException failure) {
            throw unreadable(key, failure);
        }
    }
}
