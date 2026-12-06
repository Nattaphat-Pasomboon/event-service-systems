package com.event.backend.modules.admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** ผลพิจารณาคำขอ ถ้า decision เป็น REJECT ต้องมีหัวข้อและรายละเอียดเหตุผล ถ้าเป็น APPROVE ห้ามส่งเหตุผล */
public record OrganizerDecisionRequest(@NotNull Decision decision,
                                       @Size(max = 150) String rejectTopic,
                                       @Size(max = 2000) String rejectDetail) {

    public enum Decision { APPROVE, REJECT }
}
