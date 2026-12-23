package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FileUploadServiceTest {

    private static final byte[] PDF = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EncryptedFileStore encryptedFileStore = mock(EncryptedFileStore.class);
    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final FileUploadService service = new FileUploadService(userAccountRepository, encryptedFileStore,
            organizerRequestRepository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));
    private final UserAccount account = new UserAccount();

    @BeforeEach
    void givenPendingOrganizer() {
        account.setId(UUID.randomUUID());
        account.setRole(UserAccount.Role.ORGANIZER);
        account.setOrganizerStatus(UserAccount.OrganizerStatus.PENDING);
        when(userAccountRepository.findById(account.getId())).thenReturn(Optional.of(account));
    }

    @Test
    void uploadStoresTheFileUnderTheOwnerAndReturnsItsKey() {
        FileUploadResponse response = service.upload(account.getId(), file(PDF));

        assertThat(response.fileKey()).startsWith("organizer/" + account.getId() + "/").endsWith(".pdf");
        verify(encryptedFileStore).put(response.fileKey(), PDF);
    }

    @Test
    void uploadDoesNotCountExpiredFilesOrFilesOfARequest() {
        List<EncryptedFileStore.StoredFile> storedList = new ArrayList<>(storedList(UploadPolicy.MAX_UNATTACHED - 1));
        storedList.add(stored("expired", 25));
        storedList.add(stored("attached", 1));
        when(encryptedFileStore.list("organizer/" + account.getId() + "/")).thenReturn(storedList);
        when(organizerRequestRepository.findDocumentKeyByUserId(account.getId())).thenReturn(List.of("attached"));

        assertThat(service.upload(account.getId(), file(PDF)).fileKey()).endsWith(".pdf");
        verify(encryptedFileStore, never()).delete(anyString());
    }

    @Test
    void uploadRejectsWhenTooManyFilesAreStillWaiting() {
        when(encryptedFileStore.list(anyString())).thenReturn(storedList(UploadPolicy.MAX_UNATTACHED));

        assertFull();
        verify(encryptedFileStore, never()).put(anyString(), any());
    }

    @Test
    void uploadAcceptsTheLastFreeSlot() {
        when(encryptedFileStore.list(anyString())).thenReturn(storedList(UploadPolicy.MAX_UNATTACHED - 1),
                storedList(UploadPolicy.MAX_UNATTACHED));

        assertThat(service.upload(account.getId(), file(PDF)).fileKey()).endsWith(".pdf");
        verify(encryptedFileStore, never()).delete(anyString());
    }

    @Test
    void uploadTakesItsFileBackWhenAConcurrentUploadFilledTheLastSlot() {
        when(encryptedFileStore.list(anyString())).thenReturn(storedList(UploadPolicy.MAX_UNATTACHED - 1),
                storedList(UploadPolicy.MAX_UNATTACHED + 1));

        assertFull();
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(encryptedFileStore).put(key.capture(), any());
        verify(encryptedFileStore).delete(key.getValue());
    }

    @Test
    void uploadAcceptsExactly10Megabyte() {
        byte[] content = Arrays.copyOf(PDF, 10 * 1024 * 1024);

        assertThat(service.upload(account.getId(), file(content)).fileKey()).endsWith(".pdf");
    }

    @Test
    void uploadRejectsFileOver10Megabyte() {
        assertRejected(Arrays.copyOf(PDF, 10 * 1024 * 1024 + 1), "ไฟล์ต้องมีขนาดไม่เกิน 10 MB");
    }

    @Test
    void uploadRejectsEmptyFile() {
        assertRejected(new byte[0], "ต้องแนบไฟล์");
    }

    @Test
    void uploadRejectsOtherTypeEvenWhenNamedPdf() {
        assertRejected("<script>".getBytes(StandardCharsets.US_ASCII), "รับเฉพาะไฟล์ JPG, PNG หรือ PDF");
    }

    @Test
    void uploadRejectsAccountThatCannotApply() {
        account.setRole(UserAccount.Role.VENDOR);

        assertRejected(PDF, "ยื่นคำขอได้เฉพาะบัญชีผู้จัดงาน");
    }

    @Test
    void uploadRejectsUnknownAccount() {
        assertThatThrownBy(() -> service.upload(UUID.randomUUID(), file(PDF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND))
                .hasMessage("ไม่พบบัญชีผู้ใช้");
    }

    private void assertRejected(byte[] content, String message) {
        assertThatThrownBy(() -> service.upload(account.getId(), file(content)))
                .isInstanceOf(BusinessException.class)
                .hasMessage(message);
        verifyNoInteractions(encryptedFileStore);
    }

    private void assertFull() {
        assertThatThrownBy(() -> service.upload(account.getId(), file(PDF)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS))
                .hasMessage("อัปโหลดไฟล์ครบจำนวนแล้ว กรุณาลองใหม่ภายหลัง");
    }

    private static List<EncryptedFileStore.StoredFile> storedList(int size) {
        return IntStream.range(0, size).mapToObj(index -> stored("file-" + index, 1)).toList();
    }

    private static EncryptedFileStore.StoredFile stored(String key, int ageHour) {
        return new EncryptedFileStore.StoredFile(key, Instant.now().minus(ageHour, ChronoUnit.HOURS));
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "id-card.pdf", "application/pdf", content);
    }
}
