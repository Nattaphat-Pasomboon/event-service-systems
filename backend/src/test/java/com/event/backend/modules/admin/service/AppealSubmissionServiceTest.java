package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.dto.AppealSubmitted;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppealSubmissionServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1'};

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AccountSuspensionRepository suspensionRepository = mock(AccountSuspensionRepository.class);
    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final EncryptedFileStore store = mock(EncryptedFileStore.class);
    private final AppealSubmissionService service = new AppealSubmissionService(userAccountRepository,
            suspensionRepository, appealRepository, store, TransactionOperations.withoutTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount vendor = new UserAccount();
    private final AccountSuspension suspension = new AccountSuspension();

    @BeforeEach
    void givenSuspendedVendor() {
        vendor.setId(UUID.randomUUID());
        vendor.setStatus(UserAccount.Status.SUSPENDED);
        suspension.setId(UUID.randomUUID());
        suspension.setUser(vendor);
        suspension.setSuspendedAt(LocalDateTime.now());
        when(userAccountRepository.findById(vendor.getId())).thenReturn(Optional.of(vendor));
        when(userAccountRepository.findByIdForUpdate(vendor.getId())).thenReturn(Optional.of(vendor));
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(vendor.getId())).thenReturn(List.of(suspension));
        when(appealRepository.findLastCodeNumber()).thenReturn(4L);
    }

    @Test
    void savesAppealWithNumberedCodeAndEncryptedEvidence() {
        AppealSubmitted result = service.submit(vendor.getId(), "  ผมไม่ได้ทำผิด  ", List.of(
                new MockMultipartFile("files", "a.png", "image/png", PNG),
                new MockMultipartFile("files", "b.pdf", "application/pdf", PDF)));

        ArgumentCaptor<Appeal> saved = ArgumentCaptor.forClass(Appeal.class);
        verify(appealRepository).saveAndFlush(saved.capture());
        Appeal appeal = saved.getValue();
        assertThat(appeal.getCode()).isEqualTo("AP-0005");
        assertThat(appeal.getMessage()).isEqualTo("ผมไม่ได้ทำผิด");
        assertThat(appeal.getStatus()).isEqualTo(Appeal.Status.PENDING);
        assertThat(appeal.getSuspension()).isSameAs(suspension);
        assertThat(appeal.getAttachmentList()).hasSize(2)
                .allSatisfy(file -> assertThat(file.getFileKey()).startsWith("appeal/" + vendor.getId() + "/"));
        assertThat(result.code()).isEqualTo("AP-0005");
        assertThat(result.attachmentCount()).isEqualTo(2);
        verify(store, org.mockito.Mockito.times(2)).put(anyString(), any());
    }

    @Test
    void evidenceIsOptional() {
        AppealSubmitted result = service.submit(vendor.getId(), "ขออุทธรณ์", null);

        assertThat(result.attachmentCount()).isZero();
        verify(store, never()).put(anyString(), any());
    }

    @Test
    void emptyFileParts_areIgnored() {
        AppealSubmitted result = service.submit(vendor.getId(), "ขออุทธรณ์",
                List.of(new MockMultipartFile("files", "", "application/octet-stream", new byte[0])));

        assertThat(result.attachmentCount()).isZero();
    }

    @Test
    void rejectsBlankOrTooLongReason() {
        assertThatThrownBy(() -> service.submit(vendor.getId(), "   ", List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("เหตุผล");
        assertThatThrownBy(() -> service.submit(vendor.getId(), null, List.of()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.submit(vendor.getId(), "ก".repeat(2001), List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("2000");
        verify(appealRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMoreThanThreeFiles() {
        List<MockMultipartFile> four = java.util.stream.IntStream.range(0, 4)
                .mapToObj(i -> new MockMultipartFile("files", "f" + i + ".png", "image/png", PNG)).toList();

        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์", List.copyOf(four)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("3 ไฟล์");
        verify(store, never()).put(anyString(), any());
    }

    @Test
    void rejectsUnsupportedOrOversizedFileBeforeWritingAnything() {
        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์", List.of(
                new MockMultipartFile("files", "a.png", "image/png", PNG),
                new MockMultipartFile("files", "x.exe", "application/octet-stream", new byte[]{1, 2, 3}))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("JPG, PNG หรือ PDF");
        byte[] big = new byte[3 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์",
                List.of(new MockMultipartFile("files", "big.png", "image/png", big))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("3 MB");
        verify(store, never()).put(anyString(), any());
    }

    @Test
    void activeAccountHasNothingToAppeal() {
        vendor.setStatus(UserAccount.Status.ACTIVE);

        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์", List.of()))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(appealRepository, never()).saveAndFlush(any());
    }

    @Test
    void onlyOneAppealPerSuspension() {
        when(appealRepository.existsBySuspension_Id(suspension.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์", List.of(
                new MockMultipartFile("files", "a.png", "image/png", PNG))))
                .isInstanceOfSatisfying(BusinessException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(failure.getMessage()).contains("ยื่นอุทธรณ์");
                });
        verify(store, never()).put(anyString(), any());
        verify(appealRepository, never()).saveAndFlush(any());
    }

    @Test
    void usesTheNewestOpenSuspension() {
        AccountSuspension newer = new AccountSuspension();
        newer.setId(UUID.randomUUID());
        newer.setSuspendedAt(suspension.getSuspendedAt().plusDays(1));
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(vendor.getId()))
                .thenReturn(List.of(suspension, newer));

        service.submit(vendor.getId(), "ขออุทธรณ์", List.of());

        ArgumentCaptor<Appeal> saved = ArgumentCaptor.forClass(Appeal.class);
        verify(appealRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getSuspension()).isSameAs(newer);
    }

    @Test
    void removesUploadedFilesWhenSavingFails() {
        when(appealRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.submit(vendor.getId(), "ขออุทธรณ์", List.of(
                new MockMultipartFile("files", "a.png", "image/png", PNG))))
                .isInstanceOfSatisfying(BusinessException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));

        ArgumentCaptor<String> written = ArgumentCaptor.forClass(String.class);
        verify(store).put(written.capture(), any());
        verify(store).delete(written.getValue());
    }
}
