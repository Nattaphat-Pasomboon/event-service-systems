package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.AccountSuspension;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** type: TEMPORARY (ชั่วคราว จนกว่า Admin จะเปิดใช้งาน) หรือ PERMANENT (ถาวร) ต้องระบุเหตุผลเสมอ */
public record AccountSuspendRequest(@NotNull AccountSuspension.Type type,
                                    @NotBlank @Size(max = 2000) String reason) {
}
