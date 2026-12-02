package com.event.backend.modules.admin;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.response.ApiResponse;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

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
            status.put("mysql", "DOWN: " + e.getMessage());
        }
        try {
            boolean ok = minio.bucketExists(BucketExistsArgs.builder().bucket(storage.bucketName()).build());
            status.put("minio", ok ? "UP" : "UP (bucket missing)");
        } catch (Exception e) {
            status.put("minio", "DOWN: " + e.getMessage());
        }
        return ApiResponse.ok(status);
    }
}
