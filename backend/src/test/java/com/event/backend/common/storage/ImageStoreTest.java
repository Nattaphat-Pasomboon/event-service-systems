package com.event.backend.common.storage;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.MinioException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ImageStoreTest {

    private final MinioClient minioClient = mock(MinioClient.class);
    private final MinioClient presignClient = mock(MinioClient.class);
    private final ImageStore store = new ImageStore(minioClient,
            new StorageProperties("http://minio:9000", "http://localhost:9000", "a", "b", "bucket", 5),
            presignClient);

    @Test
    void putKeepsTheImageContentType() throws Exception {
        store.put("event/a/1.png", new byte[]{1, 2}, "image/png");

        ArgumentCaptor<PutObjectArgs> args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(args.capture());
        assertThat(args.getValue().contentType()).hasToString("image/png");
        assertThat(args.getValue().object()).isEqualTo("event/a/1.png");
    }

    @Test
    void urlIsSignedForThePublicHost() throws Exception {
        when(presignClient.getPresignedObjectUrl(any())).thenReturn("http://localhost:9000/signed");

        assertThat(store.url("event/a/1.png")).isEqualTo("http://localhost:9000/signed");
        verifyNoInteractions(minioClient);
    }

    @Test
    void signingFailureBecomesBadGateway() throws Exception {
        when(presignClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenThrow(new MinioException("boom"));

        assertThatThrownBy(() -> store.url("event/a/1.png"))
                .hasMessage("สร้างลิงก์รูปไม่สำเร็จ")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }
}
