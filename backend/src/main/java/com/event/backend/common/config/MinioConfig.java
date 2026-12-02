package com.event.backend.common.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class MinioConfig {

    private static final Logger log = LoggerFactory.getLogger(MinioConfig.class);

    @Bean
    public MinioClient minioClient(StorageProperties props) {
        return MinioClient.builder()
                .endpoint(props.endpoint())
                .credentials(props.accessKey(), props.secretKey())
                .build();
    }

    /** สร้าง bucket อัตโนมัติตอนเริ่มแอป (ไม่ทำให้แอปล้มถ้า MinIO ยังไม่พร้อม) */
    @Bean
    public ApplicationRunner ensureBucket(MinioClient client, StorageProperties props) {
        return args -> {
            try {
                boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(props.bucketName()).build());
                if (!exists) {
                    client.makeBucket(MakeBucketArgs.builder().bucket(props.bucketName()).build());
                    log.info("Created MinIO bucket '{}'", props.bucketName());
                }
            } catch (Exception e) {
                log.warn("Could not verify MinIO bucket '{}': {}", props.bucketName(), e.getMessage());
            }
        };
    }
}
