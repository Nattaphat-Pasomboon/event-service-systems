package com.event.backend.modules.admin.service;

import com.event.backend.modules.admin.dto.MyAppealView;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.AppealAttachment;
import com.event.backend.modules.admin.repository.AppealRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MyAppealServiceTest {

    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final MyAppealService service = new MyAppealService(appealRepository);

    @Test
    void showsOutcomeNoteAndWhetherTheSuspensionIsStillActive() {
        UUID userId = UUID.randomUUID();
        AccountSuspension suspension = new AccountSuspension();
        suspension.setType(AccountSuspension.Type.TEMPORARY);
        suspension.setReason("ฝ่าฝืนกติกา");
        Appeal rejected = new Appeal();
        rejected.setId(UUID.randomUUID());
        rejected.setCode("AP-0002");
        rejected.setSuspension(suspension);
        rejected.setMessage("ขออุทธรณ์");
        rejected.setStatus(Appeal.Status.REJECTED);
        rejected.setDecisionNote("หลักฐานไม่พอ");
        rejected.setDecidedAt(LocalDateTime.of(2026, 12, 14, 10, 0));
        rejected.getAttachmentList().add(new AppealAttachment());
        when(appealRepository.findBySuspension_User_IdOrderByCreatedAtDesc(userId)).thenReturn(List.of(rejected));

        List<MyAppealView> views = service.list(userId);

        assertThat(views).singleElement().satisfies(view -> {
            assertThat(view.code()).isEqualTo("AP-0002");
            assertThat(view.status()).isEqualTo(Appeal.Status.REJECTED);
            assertThat(view.decisionNote()).isEqualTo("หลักฐานไม่พอ");
            assertThat(view.attachmentCount()).isEqualTo(1);
            assertThat(view.suspensionReason()).isEqualTo("ฝ่าฝืนกติกา");
            assertThat(view.suspensionActive()).isTrue();
        });
        suspension.setLiftedAt(LocalDateTime.now());
        assertThat(service.list(userId).getFirst().suspensionActive()).isFalse();
    }
}
