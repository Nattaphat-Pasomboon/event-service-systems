package com.event.backend.modules.admin;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbc;
    private final MinioClient minio;
    private final StorageProperties storage;

    public HealthController(JdbcTemplate jdbc, MinioClient minio, StorageProperties storage) {
        this.jdbc = jdbc;
        this.minio = minio;
        this.storage = storage;
    }

    @GetMapping
    public ApiResponse<Map<String, String>> health() {
        Map<String, String> status = new LinkedHashMap<>();
        status.put("app", "UP");
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            status.put("mysql", "UP");
        } catch (Exception e) {
            // endpoint นี้เปิดสาธารณะ รายละเอียดอยู่ใน log เท่านั้น
            log.warn("health check: mysql unavailable", e);
            status.put("mysql", "DOWN");
        }
        try {
            boolean ok = minio.bucketExists(BucketExistsArgs.builder().bucket(storage.bucketName()).build());
            status.put("minio", ok ? "UP" : "UP (bucket missing)");
        } catch (Exception e) {
            log.warn("health check: minio unavailable", e);
            status.put("minio", "DOWN");
        }
        return ApiResponse.ok(status);
    }
}
