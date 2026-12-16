package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.dto.AppealSubmitted;
import com.event.backend.modules.admin.dto.MyAppealView;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.dto.AppealDetail;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class AppealSubmissionIntegrationTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1};

    @Autowired
    AppealSubmissionService submissionService;
    @Autowired
    MyAppealService myAppealService;
    @Autowired
    AdminAppealService adminAppealService;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;
    @MockitoBean
    EncryptedFileStore encryptedFileStore;

    @Test
    void suspendedVendorAppealsOnceAndAdminAndOwnerSeeTheEvidence() {
        UserAccount admin = account(RegisterRequest.Role.VENDOR);
        UserAccount vendor = account(RegisterRequest.Role.VENDOR);
        vendor.setStatus(UserAccount.Status.SUSPENDED);
        AccountSuspension suspension = new AccountSuspension();
        suspension.setUser(vendor);
        suspension.setType(AccountSuspension.Type.TEMPORARY);
        suspension.setReason("ฝ่าฝืนกติกา");
        suspension.setSuspendedBy(admin);
        suspension.setSuspendedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(suspension);
        entityManager.flush();

        AppealSubmitted submitted = submissionService.submit(vendor.getId(), "ผมไม่ได้ทำผิด", List.of(
                new MockMultipartFile("files", "a.png", "image/png", PNG),
                new MockMultipartFile("files", "b.png", "image/png", PNG)));
        entityManager.flush();
        entityManager.clear();

        assertThat(submitted.code()).startsWith("AP-");
        assertThat(submitted.status()).isEqualTo(Appeal.Status.PENDING);
        List<MyAppealView> mine = myAppealService.list(vendor.getId());
        assertThat(mine).singleElement().satisfies(view -> {
            assertThat(view.id()).isEqualTo(submitted.id());
            assertThat(view.attachmentCount()).isEqualTo(2);
            assertThat(view.suspensionReason()).isEqualTo("ฝ่าฝืนกติกา");
            assertThat(view.suspensionActive()).isTrue();
        });
        AppealDetail detail = adminAppealService.detail(submitted.id());
        assertThat(detail.hasAttachment()).isTrue();
        assertThat(detail.attachmentList()).hasSize(2);
        assertThat(detail.message()).isEqualTo("ผมไม่ได้ทำผิด");

        assertThatThrownBy(() -> submissionService.submit(vendor.getId(), "ขออีกครั้ง", List.of()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ยื่นอุทธรณ์");
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
