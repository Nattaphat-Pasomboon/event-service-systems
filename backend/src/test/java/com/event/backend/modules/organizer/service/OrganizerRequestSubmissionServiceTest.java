package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreate;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreated;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrganizerRequestSubmissionServiceTest {

    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EncryptedFileStore encryptedFileStore = mock(EncryptedFileStore.class);
    private boolean inTransaction;
    private final TransactionOperations transaction = new TransactionOperations() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            inTransaction = true;
            try {
                return action.doInTransaction(new SimpleTransactionStatus());
            } finally {
                inTransaction = false;
            }
        }
    };
    private final OrganizerRequestSubmissionService service = new OrganizerRequestSubmissionService(
            organizerRequestRepository, userAccountRepository, encryptedFileStore, transaction, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount applicant = new UserAccount();
    private String idCardKey;

    @BeforeEach
    void givenRejectedOrganizerWithUploadedFile() {
        applicant.setId(UUID.randomUUID());
        applicant.setRole(UserAccount.Role.ORGANIZER);
        applicant.setOrganizerStatus(UserAccount.OrganizerStatus.REJECTED);
        idCardKey = ownKey();
        when(userAccountRepository.findById(applicant.getId())).thenReturn(Optional.of(applicant));
        when(userAccountRepository.findByIdForUpdate(applicant.getId())).thenReturn(Optional.of(applicant));
        when(encryptedFileStore.uploadedAt(anyString())).thenReturn(Optional.of(Instant.now()));
        when(organizerRequestRepository.findLastCodeNumber()).thenReturn(11L);
    }

    @Test
    void submitSavesRequestWithEveryDocumentAndPutsAccountBackToPending() {
        String registrationKey = ownKey();
        String photoKey = ownKey();

        OrganizerRequestCreated created = service.submit(applicant.getId(),
                form(idCardKey, registrationKey, List.of(photoKey)));

        OrganizerRequest request = saved();
        assertThat(request.getUser()).isSameAs(applicant);
        assertThat(request.getContactName()).isEqualTo("สมชาย ใจดี");
        assertThat(request.getBusinessDetail()).isNull();
        assertThat(request.getDocumentList())
                .extracting(OrganizerDocument::getType, OrganizerDocument::getFileKey)
                .containsExactly(tuple(OrganizerDocument.Type.ID_CARD, idCardKey),
                        tuple(OrganizerDocument.Type.BUSINESS_REGISTRATION, registrationKey),
                        tuple(OrganizerDocument.Type.BUSINESS_PHOTO, photoKey));
        assertThat(created.code()).isEqualTo("ORG-0012");
        assertThat(created.status()).isEqualTo(OrganizerRequest.Status.PENDING);
        assertThat(created.reviewDueAt())
                .isEqualTo(BusinessDay.add(created.submittedAt(), 3));
        assertThat(applicant.getOrganizerStatus()).isEqualTo(UserAccount.OrganizerStatus.PENDING);
    }

    @Test
    void submitNeedsOnlyTheIdCard() {
        service.submit(applicant.getId(), form(idCardKey, "  ", null));

        assertThat(saved().getDocumentList()).hasSize(1);
    }

    @Test
    void submitRejectsSecondPendingRequest() {
        when(organizerRequestRepository.existsByUser_IdAndStatus(applicant.getId(), OrganizerRequest.Status.PENDING))
                .thenReturn(true);

        assertRejected(form(idCardKey, null, null), HttpStatus.CONFLICT, "มีคำขอที่รอตรวจอยู่แล้ว");
    }

    @Test
    void submitRejectsAccountThatCannotApply() {
        applicant.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);

        assertRejected(form("any-key", null, null), HttpStatus.CONFLICT,
                "บัญชีนี้ได้รับอนุมัติเป็นผู้จัดงานแล้ว");
        verifyNoInteractions(encryptedFileStore);
    }

    @Test
    void submitRejectsAccountSuspendedWhileItsFilesWereBeingChecked() {
        UserAccount suspended = new UserAccount();
        suspended.setRole(UserAccount.Role.ORGANIZER);
        suspended.setStatus(UserAccount.Status.SUSPENDED);
        when(userAccountRepository.findByIdForUpdate(applicant.getId())).thenReturn(Optional.of(suspended));

        assertRejected(form(idCardKey, null, null), HttpStatus.FORBIDDEN, "บัญชีนี้ถูกระงับการใช้งาน");
    }

    @Test
    void submitRejectsFileOfAnotherAccount() {
        String foreign = FileKeySpace.ORGANIZER_DOCUMENT.create(UUID.randomUUID(), "pdf");

        assertRejected(form(foreign, null, null), HttpStatus.BAD_REQUEST, "ไม่พบไฟล์แนบ กรุณาอัปโหลดใหม่");
        verify(encryptedFileStore, never()).uploadedAt(foreign);
    }

    @Test
    void submitRejectsKeyThatWasNeverUploaded() {
        when(encryptedFileStore.uploadedAt(idCardKey)).thenReturn(Optional.empty());

        assertRejected(form(idCardKey, null, null), HttpStatus.BAD_REQUEST, "ไม่พบไฟล์แนบ กรุณาอัปโหลดใหม่");
    }

    @Test
    void submitRejectsTheSameFileTwice() {
        assertRejected(form(idCardKey, idCardKey, null), HttpStatus.BAD_REQUEST, "แนบไฟล์เดียวกันซ้ำไม่ได้");
    }

    @Test
    void submitAsksToRetryWhenTheCodeWasTakenConcurrently() {
        when(organizerRequestRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.submit(applicant.getId(), form(idCardKey, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessage("มีคำขอเข้ามาพร้อมกัน กรุณาส่งอีกครั้ง");
    }

    @Test
    void submitRecordsWhenEachFileWasUploaded() {
        Instant uploaded = Instant.now().minus(2, ChronoUnit.HOURS);
        when(encryptedFileStore.uploadedAt(idCardKey)).thenReturn(Optional.of(uploaded));

        service.submit(applicant.getId(), form(idCardKey, null, null));

        assertThat(saved().getDocumentList()).extracting(OrganizerDocument::getUploadedAt)
                .containsExactly(LocalDateTime.ofInstant(uploaded, ZoneId.of("Asia/Bangkok")));
    }

    @Test
    void submitRejectsUnusedFileThatIsAboutToExpire() {
        when(encryptedFileStore.uploadedAt(idCardKey))
                .thenReturn(Optional.of(Instant.now().minus(23, ChronoUnit.HOURS).minusSeconds(60)));

        assertRejected(form(idCardKey, null, null), HttpStatus.BAD_REQUEST, "ไฟล์แนบหมดอายุ กรุณาอัปโหลดใหม่");
    }

    @Test
    void submitReusesAnOldFileOfAnEarlierRequest() {
        when(organizerRequestRepository.findDocumentKeyByUserId(applicant.getId())).thenReturn(List.of(idCardKey));
        when(encryptedFileStore.uploadedAt(idCardKey))
                .thenReturn(Optional.of(Instant.now().minus(30, ChronoUnit.DAYS)));

        service.submit(applicant.getId(), form(idCardKey, null, null));

        assertThat(saved().getDocumentList()).hasSize(1);
    }

    @Test
    void submitChecksFilesBeforeOpeningTheTransaction() {
        when(encryptedFileStore.uploadedAt(anyString())).thenAnswer(invocation -> {
            assertThat(inTransaction).isFalse();
            return Optional.of(Instant.now());
        });

        service.submit(applicant.getId(), form(idCardKey, null, null));

        verify(encryptedFileStore).uploadedAt(idCardKey);
    }

    private OrganizerRequest saved() {
        ArgumentCaptor<OrganizerRequest> captor = ArgumentCaptor.forClass(OrganizerRequest.class);
        verify(organizerRequestRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private String ownKey() {
        return FileKeySpace.ORGANIZER_DOCUMENT.create(applicant.getId(), "pdf");
    }

    private static OrganizerRequestCreate form(String idCardKey, String registrationKey, List<String> photoKeyList) {
        return new OrganizerRequestCreate(" สมชาย ใจดี ", "somchai@example.com", "0812345678", "ตลาดนัดใจดี",
                "จัดงานอีเวนต์", "กรุงเทพมหานคร", "  ", idCardKey, registrationKey, photoKeyList);
    }

    private void assertRejected(OrganizerRequestCreate form, HttpStatus status, String message) {
        assertThatThrownBy(() -> service.submit(applicant.getId(), form))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
        verify(organizerRequestRepository, never()).saveAndFlush(any());
    }
}
