package com.event.backend.common.storage;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.MinioException;
import io.minio.messages.Item;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** ที่เก็บไฟล์ที่มีข้อมูลส่วนบุคคล เนื้อไฟล์ใน MinIO ถูกเข้ารหัสเสมอ */
@Slf4j
@Component
@RequiredArgsConstructor
public class EncryptedFileStore {

    public record StoredFile(String key, Instant uploadedAt) {
    }

    private final MinioClient minioClient;
    private final StorageProperties storageProperties;
    private final FileCipher fileCipher;

    public void put(String key, byte[] content) {
        byte[] sealed = fileCipher.encrypt(content, key);
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(storageProperties.bucketName())
                    .object(key)
                    .stream(new ByteArrayInputStream(sealed), (long) sealed.length, -1L)
                    .contentType("application/octet-stream")
                    .build());
        } catch (MinioException | IllegalStateException failure) {
            // ต่อ MinIO ไม่ได้หรือหมดเวลา SDK โยน IllegalStateException ไม่ใช่ MinioException จึงต้องจับทั้งสองชนิด
            log.error("Could not store file {}", key, failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ");
        }
    }

    /** ว่างเมื่อไม่มีไฟล์นี้ */
    public Optional<Instant> uploadedAt(String key) {
        try {
            return Optional.of(minioClient.statObject(StatObjectArgs.builder()
                    .bucket(storageProperties.bucketName())
                    .object(key)
                    .build()).lastModified().toInstant());
        } catch (ErrorResponseException failure) {
            if (isMissing(failure)) {
                return Optional.empty();
            }
            throw unreadable(key, failure);
        } catch (MinioException | IllegalStateException failure) {
            throw unreadable(key, failure);
        }
    }

    public List<StoredFile> list(String prefix) {
        try {
            List<StoredFile> fileList = new ArrayList<>();
            for (Result<Item> result : minioClient.listObjects(ListObjectsArgs.builder()
                    .bucket(storageProperties.bucketName())
                    .prefix(prefix)
                    .recursive(true)
                    .build())) {
                Item item = result.get();
                fileList.add(new StoredFile(item.objectName(), item.lastModified().toInstant()));
            }
            return fileList;
        } catch (MinioException | IllegalStateException failure) {
            log.error("Could not list files under {}", prefix, failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "ตรวจสอบไฟล์เดิมไม่สำเร็จ");
        }
    }

    public void delete(String key) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(storageProperties.bucketName())
                    .object(key)
                    .build());
        } catch (MinioException | IllegalStateException failure) {
            log.error("Could not delete file {}", key, failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "ลบไฟล์ไม่สำเร็จ");
        }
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

    private static boolean isMissing(ErrorResponseException failure) {
        return "NoSuchKey".equals(failure.errorResponse().code());
    }

    private static BusinessException unreadable(String key, Exception failure) {
        log.error("Could not read file {}", key, failure);
        return new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ");
    }
}
