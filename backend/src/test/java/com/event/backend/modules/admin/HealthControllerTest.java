package com.event.backend.modules.admin;

import com.event.backend.common.config.StorageProperties;
import io.minio.BucketExistsArgs;
import io.minio.MinioClient;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthControllerTest {

    @Test
    void unavailableDependenciesAreReportedWithoutInternalDetail() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MinioClient minio = mock(MinioClient.class);
        StorageProperties storage = mock(StorageProperties.class);
        when(storage.bucketName()).thenReturn("event-bucket");
        when(jdbc.queryForObject("SELECT 1", Integer.class))
                .thenThrow(new IllegalStateException("Access denied for user 'event_user'@'10.0.0.5'"));
        when(minio.bucketExists(any(BucketExistsArgs.class)))
                .thenThrow(new IllegalStateException("Failed to connect to minio/10.0.0.6:9000"));

        assertThat(new HealthController(jdbc, minio, storage).health().data())
                .containsEntry("mysql", "DOWN")
                .containsEntry("minio", "DOWN");
    }
}
