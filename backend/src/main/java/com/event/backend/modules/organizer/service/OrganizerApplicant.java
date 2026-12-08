package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.user.entity.UserAccount;
import org.springframework.http.HttpStatus;

/**
 * เงื่อนไขของบัญชีที่ยื่นคำขอได้ ตรวจใน service เพราะผู้จัดงานที่ยังไม่อนุมัติไม่มี authority
 * จึงกันด้วย role ที่ SecurityConfig ไม่ได้
 */
final class OrganizerApplicant {

    private OrganizerApplicant() {
    }

    static void require(UserAccount account) {
        if (account.getRole() != UserAccount.Role.ORGANIZER) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ยื่นคำขอได้เฉพาะบัญชีผู้จัดงาน");
        }
        if (account.getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "บัญชีนี้ถูกระงับการใช้งาน");
        }
        if (account.getOrganizerStatus() == UserAccount.OrganizerStatus.APPROVED) {
            throw new BusinessException(HttpStatus.CONFLICT, "บัญชีนี้ได้รับอนุมัติเป็นผู้จัดงานแล้ว");
        }
    }
}
