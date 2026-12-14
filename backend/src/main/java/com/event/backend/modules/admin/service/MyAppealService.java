package com.event.backend.modules.admin.service;

import com.event.backend.modules.admin.dto.MyAppealView;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** ผู้ใช้ติดตามผลคำอุทธรณ์ของตัวเอง ใหม่สุดก่อน */
@Service
@RequiredArgsConstructor
public class MyAppealService {

    private final AppealRepository appealRepository;

    @Transactional(readOnly = true)
    public List<MyAppealView> list(UUID userId) {
        return appealRepository.findBySuspension_User_IdOrderByCreatedAtDesc(userId).stream()
                .map(MyAppealService::view)
                .toList();
    }

    private static MyAppealView view(Appeal appeal) {
        AccountSuspension suspension = appeal.getSuspension();
        return new MyAppealView(appeal.getId(), appeal.getCode(), appeal.getStatus(), appeal.getMessage(),
                appeal.getAttachmentList().size(), appeal.getCreatedAt(), appeal.getDecisionNote(),
                appeal.getDecidedAt(), suspension.getType(), suspension.getReason(),
                suspension.getLiftedAt() == null);
    }
}
