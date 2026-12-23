package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.TransactionPage;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AdminTransactionServiceTest {

    private final TransactionCaseRepository repository = mock(TransactionCaseRepository.class);
    private final AdminTransactionService service = new AdminTransactionService(repository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void listCountsBothEndDateAndShowsBothParty() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt", "code"));
        when(repository.search(TransactionCase.Status.OPEN, LocalDateTime.of(2026, 12, 1, 0, 0),
                LocalDateTime.of(2026, 12, 8, 0, 0), pageable))
                .thenReturn(new PageImpl<>(List.of(transactionCase()), pageable, 1));

        TransactionPage page = service.list("open", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), 0, 20);

        assertThat(page.totalElement()).isEqualTo(1);
        assertThat(page.itemList()).singleElement().satisfies(item -> {
            assertThat(item.code()).isEqualTo("TX-0001");
            assertThat(item.type()).isEqualTo(TransactionCase.Type.PAYMENT_DISPUTE);
            assertThat(item.organizer().displayName()).isEqualTo("Organizer");
            assertThat(item.vendor().displayName()).isEqualTo("Vendor");
            assertThat(item.amount()).isEqualByComparingTo("1500.00");
            assertThat(item.status()).isEqualTo(TransactionCase.Status.OPEN);
        });
    }

    @Test
    void listWithoutFilterCoversEveryStatusAndDate() {
        when(repository.search(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        service.list(null, null, null, 0, 20);

        verify(repository).search(eq((TransactionCase.Status) null), eq(LocalDateTime.of(1900, 1, 1, 0, 0)),
                eq(LocalDateTime.of(3000, 1, 1, 0, 0)), any());
    }

    @Test
    void overdueRefundExcludesResolvedAndShowsOldestDueFirst() {
        when(repository.searchOverdue(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.overdueRefund(true, 0, 20);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).searchOverdue(eq(TransactionCase.Type.REFUND_OVERDUE),
                eq(TransactionCase.Status.RESOLVED), any(LocalDateTime.class), pageable.capture());
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by("refundDueAt", "code"));
    }

    @Test
    void invalidParameterIsRejected() {
        LocalDate day = LocalDate.of(2026, 12, 8);
        assertRejected(() -> service.list("closed", null, null, 0, 20),
                "status ต้องเป็น open, resolved, monitoring หรือ escalated");
        assertRejected(() -> service.list(null, day, day.minusDays(1), 0, 20), "from ต้องไม่อยู่หลัง to");
        String outOfYear = "from และ to ต้องอยู่ระหว่างปี 1900 ถึง 2999";
        assertRejected(() -> service.list(null, null, LocalDate.MAX, 0, 20), outOfYear);
        assertRejected(() -> service.list(null, null, LocalDate.of(1800, 1, 1), 0, 20), outOfYear);
        assertRejected(() -> service.list(null, LocalDate.of(3000, 1, 1), null, 0, 20), outOfYear);
        assertRejected(() -> service.list(null, null, null, 0, 101),
                "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100");
        assertRejected(() -> service.overdueRefund(true, Integer.MAX_VALUE, 100), "page มีค่ามากเกินไป");
        assertRejected(() -> service.overdueRefund(false, 0, 20),
                "ดูได้เฉพาะการคืนเงินที่เลยกำหนด (overdue=true)");
        verifyNoInteractions(repository);
    }

    private static void assertRejected(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).hasMessage(message);
    }

    private static TransactionCase transactionCase() {
        TransactionCase found = new TransactionCase();
        found.setId(UUID.randomUUID());
        found.setCode("TX-0001");
        found.setType(TransactionCase.Type.PAYMENT_DISPUTE);
        found.setOrganizer(account("Organizer"));
        found.setVendor(account("Vendor"));
        found.setAmount(new BigDecimal("1500.00"));
        found.setCreatedAt(LocalDateTime.of(2026, 12, 3, 10, 0));
        return found;
    }

    private static UserAccount account(String name) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setDisplayName(name);
        account.setEmail(name.toLowerCase() + "@example.com");
        return account;
    }
}
