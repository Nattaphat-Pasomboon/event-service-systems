package com.event.backend.common.storage;

import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import io.minio.GetObjectResponse;
import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.StatObjectResponse;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.MinioException;
import io.minio.messages.ErrorResponse;
import io.minio.messages.Item;
import okhttp3.Headers;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EncryptedFileStoreTest {

    private final MinioClient minioClient = mock(MinioClient.class);
    private final FileCipher cipher = new FileCipher("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
    private final StorageProperties properties =
            new StorageProperties("http://minio:9000", "http://localhost:9000", "key", "secret", "event-bucket", 5);
    private final EncryptedFileStore store = new EncryptedFileStore(minioClient, properties, cipher);
    private final byte[] plain = "%PDF-1.7 secret".getBytes(StandardCharsets.UTF_8);

    @Test
    void putStoresOnlyCipherText() throws Exception {
        store.put("organizer/a/1.pdf", plain);

        ArgumentCaptor<PutObjectArgs> args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(args.capture());
        assertThat(args.getValue().bucket()).isEqualTo("event-bucket");
        assertThat(args.getValue().object()).isEqualTo("organizer/a/1.pdf");
        byte[] stored = args.getValue().stream().readAllBytes();
        assertThat(cipher.decrypt(stored, "organizer/a/1.pdf")).isEqualTo(plain);
    }

    @Test
    void putReportsUnreachableStorage() throws Exception {
        when(minioClient.putObject(any())).thenThrow(new IllegalStateException("timeout"));

        assertRejected(() -> store.put("k", plain), HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ");
    }

    @Test
    void getDecryptsTheStoredObject() throws Exception {
        givenStored(cipher.encrypt(plain, "k"));

        assertThat(store.get("k")).isEqualTo(plain);
    }

    @Test
    void getReportsContentThatCannotBeDecrypted() throws Exception {
        givenStored(plain);

        assertRejected(() -> store.get("k"), HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ");
    }

    @Test
    void getReportsMissingObject() throws Exception {
        ErrorResponseException missing = storageError("NoSuchKey");
        when(minioClient.getObject(any())).thenThrow(missing);

        assertRejected(() -> store.get("k"), HttpStatus.NOT_FOUND, "ไม่พบไฟล์ในที่เก็บ");
    }

    @Test
    void uploadedAtReadsTheObjectTime() throws Exception {
        StatObjectResponse stat = mock(StatObjectResponse.class);
        when(stat.lastModified()).thenReturn(ZonedDateTime.parse("2026-12-01T03:00:00Z"));
        when(minioClient.statObject(any())).thenReturn(stat);

        assertThat(store.uploadedAt("k")).contains(Instant.parse("2026-12-01T03:00:00Z"));
    }

    @Test
    void uploadedAtIsEmptyWhenTheObjectIsMissing() throws Exception {
        ErrorResponseException missing = storageError("NoSuchKey");
        when(minioClient.statObject(any())).thenThrow(missing);

        assertThat(store.uploadedAt("k")).isEmpty();
    }

    @Test
    void uploadedAtReportsOtherStorageFailure() throws Exception {
        ErrorResponseException denied = storageError("AccessDenied");
        when(minioClient.statObject(any())).thenThrow(denied).thenThrow(new MinioException("down"));

        assertRejected(() -> store.uploadedAt("k"), HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ");
        assertRejected(() -> store.uploadedAt("k"), HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ");
    }

    @Test
    void listReturnsKeyAndTimeOfEveryObjectUnderThePrefix() throws Exception {
        Item item = mock(Item.class);
        when(item.objectName()).thenReturn("organizer/a/1.pdf");
        when(item.lastModified()).thenReturn(ZonedDateTime.parse("2026-12-01T03:00:00Z"));
        when(minioClient.listObjects(any())).thenReturn(List.of(new Result<>(item)));

        assertThat(store.list("organizer/")).containsExactly(new EncryptedFileStore.StoredFile(
                "organizer/a/1.pdf", Instant.parse("2026-12-01T03:00:00Z")));

        ArgumentCaptor<ListObjectsArgs> args = ArgumentCaptor.forClass(ListObjectsArgs.class);
        verify(minioClient).listObjects(args.capture());
        assertThat(args.getValue().prefix()).isEqualTo("organizer/");
        // ไฟล์อยู่ในโฟลเดอร์ย่อยของแต่ละบัญชี ถ้าไม่ recursive จะได้แค่ชื่อโฟลเดอร์
        assertThat(args.getValue().recursive()).isTrue();
    }

    @Test
    void listReportsStorageFailure() {
        when(minioClient.listObjects(any())).thenReturn(List.of(new Result<Item>(new MinioException("down"))));

        assertRejected(() -> store.list("organizer/a/"), HttpStatus.BAD_GATEWAY, "ตรวจสอบไฟล์เดิมไม่สำเร็จ");
    }

    @Test
    void deleteRemovesTheObject() throws Exception {
        store.delete("organizer/a/1.pdf");

        ArgumentCaptor<RemoveObjectArgs> args = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minioClient).removeObject(args.capture());
        assertThat(args.getValue().object()).isEqualTo("organizer/a/1.pdf");
    }

    @Test
    void deleteReportsStorageFailure() throws Exception {
        doThrow(new IllegalStateException("timeout")).when(minioClient).removeObject(any());

        assertRejected(() -> store.delete("k"), HttpStatus.BAD_GATEWAY, "ลบไฟล์ไม่สำเร็จ");
    }

    private void givenStored(byte[] content) throws Exception {
        when(minioClient.getObject(any())).thenReturn(new GetObjectResponse(Headers.of(), "event-bucket", null, "k",
                new ByteArrayInputStream(content)));
    }

    private static ErrorResponseException storageError(String code) {
        ErrorResponse response = mock(ErrorResponse.class);
        when(response.code()).thenReturn(code);
        ErrorResponseException error = mock(ErrorResponseException.class);
        when(error.errorResponse()).thenReturn(response);
        return error;
    }

    private static void assertRejected(ThrowingCallable call, HttpStatus status, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
    }
}
