package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.user.entity.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** refundDueAt เป็น null ได้ในกรณีข้อพิพาทเรื่องชำระเงิน */
public record TransactionSummary(UUID id, String code, TransactionCase.Type type, Party organizer, Party vendor,
                                 BigDecimal amount, TransactionCase.Status status, LocalDateTime refundDueAt,
                                 LocalDateTime createdAt) {

    public record Party(UUID id, String displayName, String email) {

        public static Party from(UserAccount account) {
            return account == null ? null : new Party(account.getId(), account.getDisplayName(), account.getEmail());
        }
    }

    public static TransactionSummary from(TransactionCase found) {
        return new TransactionSummary(found.getId(), found.getCode(), found.getType(),
                Party.from(found.getOrganizer()), Party.from(found.getVendor()), found.getAmount(),
                found.getStatus(), found.getRefundDueAt(), found.getCreatedAt());
    }
}
