package com.event.backend.modules.admin.dto;

import jakarta.validation.constraints.NotNull;

/** ผลการตรวจ 4 ข้อของคำขอ ต้องส่งครบทุกช่อง เพื่อไม่ให้ช่องที่ลืมส่งถูกตีความเป็น "ไม่ผ่าน" */
public record OrganizerChecklist(@NotNull Boolean dataComplete, @NotNull Boolean documentValid,
                                 @NotNull Boolean nameMatched, @NotNull Boolean historyTrusted) {
}
