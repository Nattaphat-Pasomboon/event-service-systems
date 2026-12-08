package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizerApplicantTest {

    @Test
    void requireAcceptsActiveOrganizerThatIsPendingOrRejected() {
        assertThatCode(() -> OrganizerApplicant.require(account(UserAccount.Role.ORGANIZER,
                UserAccount.Status.ACTIVE, UserAccount.OrganizerStatus.PENDING))).doesNotThrowAnyException();
        assertThatCode(() -> OrganizerApplicant.require(account(UserAccount.Role.ORGANIZER,
                UserAccount.Status.ACTIVE, UserAccount.OrganizerStatus.REJECTED))).doesNotThrowAnyException();
    }

    @Test
    void requireRejectsOtherRole() {
        assertRejected(account(UserAccount.Role.VENDOR, UserAccount.Status.ACTIVE, null),
                HttpStatus.FORBIDDEN, "ยื่นคำขอได้เฉพาะบัญชีผู้จัดงาน");
    }

    @Test
    void requireRejectsSuspendedAccount() {
        assertRejected(account(UserAccount.Role.ORGANIZER, UserAccount.Status.SUSPENDED,
                UserAccount.OrganizerStatus.PENDING), HttpStatus.FORBIDDEN, "บัญชีนี้ถูกระงับการใช้งาน");
    }

    @Test
    void requireRejectsApprovedOrganizer() {
        assertRejected(account(UserAccount.Role.ORGANIZER, UserAccount.Status.ACTIVE,
                        UserAccount.OrganizerStatus.APPROVED), HttpStatus.CONFLICT,
                "บัญชีนี้ได้รับอนุมัติเป็นผู้จัดงานแล้ว");
    }

    private static UserAccount account(UserAccount.Role role, UserAccount.Status status,
                                       UserAccount.OrganizerStatus organizerStatus) {
        UserAccount account = new UserAccount();
        account.setRole(role);
        account.setStatus(status);
        account.setOrganizerStatus(organizerStatus);
        return account;
    }

    private static void assertRejected(UserAccount account, HttpStatus status, String message) {
        assertThatThrownBy(() -> OrganizerApplicant.require(account))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
    }
}
