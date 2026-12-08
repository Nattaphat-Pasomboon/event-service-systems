package com.event.backend.common.storage;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.Http;
import io.minio.MinioClient;
import io.minio.errors.MinioException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** รูปที่ตั้งใจให้คนทั่วไปเห็น จึงไม่เข้ารหัสและเปิดผ่านลิงก์อายุสั้น */
@Slf4j
@Component
public class ImageStore extends MinioObjectStore {

    private final MinioClient presignMinioClient;

    public ImageStore(MinioClient minioClient, StorageProperties storageProperties,
                      @Qualifier("presignMinioClient") MinioClient presignMinioClient) {
        super(minioClient, storageProperties);
        this.presignMinioClient = presignMinioClient;
    }

    public void put(String key, byte[] content, String contentType) {
        write(key, content, contentType);
    }

    public String url(String key) {
        try {
            return presignMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Http.Method.GET)
                    .bucket(storageProperties.bucketName())
                    .object(key)
                    .expiry(storageProperties.presignExpiryMinutes(), TimeUnit.MINUTES)
                    .build());
        } catch (MinioException failure) {
            log.error("Could not sign URL for image {}", key, failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "สร้างลิงก์รูปไม่สำเร็จ");
        }
    }
}
