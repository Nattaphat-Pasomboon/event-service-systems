package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AppealDetail;
import com.event.backend.modules.admin.dto.AppealPage;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminAppealServiceTest {

    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final AdminAppealService service = new AdminAppealService(appealRepository);

    @Test
    void listFiltersByStatusOldestFirst() {
        Appeal appeal = appeal();
        PageRequest pageable = PageRequest.of(0, 20, Sort.by("createdAt", "code"));
        when(appealRepository.findByStatus(Appeal.Status.PENDING, pageable))
                .thenReturn(new PageImpl<>(List.of(appeal), pageable, 1));

        appeal.getSuspension().setLiftedAt(LocalDateTime.of(2026, 1, 1, 9, 0));

        AppealPage page = service.list("pending", 0, 20);

        assertThat(page.totalElement()).isEqualTo(1);
        assertThat(page.itemList()).singleElement().satisfies(item -> {
            assertThat(item.code()).isEqualTo("AP-0001");
            assertThat(item.email()).isEqualTo("v@example.com");
            assertThat(item.suspensionType()).isEqualTo(AccountSuspension.Type.TEMPORARY);
            assertThat(item.suspensionLiftedAt()).isEqualTo(LocalDateTime.of(2026, 1, 1, 9, 0));
        });
    }

    @Test
    void detailShowsOriginalSuspensionAndAttachmentFlag() {
        Appeal appeal = appeal();
        when(appealRepository.findById(appeal.getId())).thenReturn(Optional.of(appeal));

        AppealDetail detail = service.detail(appeal.getId());

        assertThat(detail.message()).isEqualTo("ขออุทธรณ์");
        assertThat(detail.hasAttachment()).isTrue();
        assertThat(detail.decidedByName()).isNull();
        assertThat(detail.suspension().reason()).isEqualTo("ผิดกติกา");
        assertThat(detail.suspension().suspendedByName()).isEqualTo("Admin");
    }

    @Test
    void invalidParametersAreRejected() {
        String outOfRange = "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100";
        assertRejected(() -> service.list("unknown", 0, 20), "status ต้องเป็น pending, accepted หรือ rejected");
        assertRejected(() -> service.list("pending", -1, 20), outOfRange);
        assertRejected(() -> service.list("pending", 0, 101), outOfRange);
        assertRejected(() -> service.list("pending", Integer.MAX_VALUE, 100), "page มีค่ามากเกินไป");
        assertRejected(() -> service.detail(UUID.randomUUID()), "ไม่พบคำอุทธรณ์");
        verify(appealRepository, never()).findByStatus(any(), any());
    }

    private static void assertRejected(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).hasMessage(message);
    }

    private static Appeal appeal() {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setRole(UserAccount.Role.VENDOR);
        user.setStatus(UserAccount.Status.SUSPENDED);
        user.setEmail("v@example.com");
        user.setDisplayName("Somchai");
        UserAccount admin = new UserAccount();
        admin.setDisplayName("Admin");
        AccountSuspension suspension = new AccountSuspension();
        suspension.setUser(user);
        suspension.setSuspendedBy(admin);
        suspension.setType(AccountSuspension.Type.TEMPORARY);
        suspension.setReason("ผิดกติกา");
        Appeal appeal = new Appeal();
        appeal.setId(UUID.randomUUID());
        appeal.setCode("AP-0001");
        appeal.setSuspension(suspension);
        appeal.setMessage("ขออุทธรณ์");
        appeal.setFileKey("appeal/AP-0001.pdf");
        appeal.setStatus(Appeal.Status.PENDING);
        return appeal;
    }
}
