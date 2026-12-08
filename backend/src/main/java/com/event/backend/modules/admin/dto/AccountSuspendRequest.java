package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.AccountSuspension;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * type: TEMPORARY (ชั่วคราว จนกว่า Admin จะเปิดใช้งาน) หรือ PERMANENT (ถาวร) ต้องระบุเหตุผลเสมอ
 * ไม่ส่ง type คือ TEMPORARY เพราะย้อนกลับได้ การระงับถาวรต้องระบุเอง
 */
public record AccountSuspendRequest(AccountSuspension.Type type,
                                    @NotBlank @Size(max = 2000) String reason) {

    public AccountSuspendRequest {
        if (type == null) {
            type = AccountSuspension.Type.TEMPORARY;
        }
    }
}
