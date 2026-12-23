package com.event.backend.modules.penalty.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.penalty.dto.BookingAppealDecision;
import com.event.backend.modules.penalty.dto.BookingAppealForm;
import com.event.backend.modules.penalty.dto.BookingAppealPage;
import com.event.backend.modules.penalty.dto.BookingAppealView;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.entity.BookingAppeal;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.BookingAppealRepository;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.account;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingAppealServiceTest {

    private final BookingAppealRepository appealRepository = mock(BookingAppealRepository.class);
    private final VendorPenaltyRepository penaltyRepository = mock(VendorPenaltyRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final BookingEligibility eligibility = mock(BookingEligibility.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final BookingAppealService service = new BookingAppealService(appealRepository, penaltyRepository,
            userAccountRepository, eligibility, publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount vendor = account("vendor@example.com", "ผู้ค้า");
    private final UserAccount admin = account("admin@example.com", "แอดมิน");
    private final UUID vendorId = vendor.getId();
    private final VendorPenalty penalty = new VendorPenalty(vendorId, LocalDateTime.now());

    {
        when(userAccountRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.of(vendor));
        when(userAccountRepository.getReferenceById(admin.getId())).thenReturn(admin);
        when(penaltyRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.of(penalty));
        when(appealRepository.saveAndFlush(any(BookingAppeal.class))).thenAnswer(call -> call.getArgument(0));
        penalty.setStatus(VendorPenalty.Status.APPEAL_REQUIRED);
        penalty.setNoShowCount(2);
    }

    // ---------- ยื่นอุทธรณ์ ----------

    @Test
    void vendorNeedingAppealSubmitsOne() {
        BookingAppealView view = service.submit(vendorId, new BookingAppealForm("  ขอสิทธิ์คืน รถเสียวันงาน  "));

        assertThat(view.status()).isEqualTo(BookingAppeal.Status.PENDING);
        assertThat(view.message()).isEqualTo("ขอสิทธิ์คืน รถเสียวันงาน");
        assertThat(view.vendorId()).isEqualTo(vendorId);
        ArgumentCaptor<BookingAppeal> saved = ArgumentCaptor.forClass(BookingAppeal.class);
        verify(appealRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getVendor()).isSameAs(vendor);
        assertThat(saved.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void vendorWithoutPenaltyOrActiveCannotAppeal() {
        when(penaltyRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.empty());
        assertConflict(() -> service.submit(vendorId, new BookingAppealForm("x")), "ไม่ต้องอุทธรณ์");
        penalty.setStatus(VendorPenalty.Status.ACTIVE);
        when(penaltyRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.of(penalty));
        assertConflict(() -> service.submit(vendorId, new BookingAppealForm("x")), "ไม่ต้องอุทธรณ์");
        verify(appealRepository, never()).saveAndFlush(any());
    }

    @Test
    void bannedVendorCannotAppeal() {
        penalty.setStatus(VendorPenalty.Status.BANNED);

        assertConflict(() -> service.submit(vendorId, new BookingAppealForm("x")), "ห้ามจอง 6 เดือน");
    }

    @Test
    void secondPendingAppealIsConflict() {
        when(appealRepository.existsByVendor_IdAndStatus(vendorId, BookingAppeal.Status.PENDING)).thenReturn(true);

        assertConflict(() -> service.submit(vendorId, new BookingAppealForm("x")), "รอพิจารณาอยู่แล้ว");
    }

    @Test
    void racingSubmitLosesToUniqueKey() {
        when(appealRepository.saveAndFlush(any(BookingAppeal.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertConflict(() -> service.submit(vendorId, new BookingAppealForm("x")), "รอพิจารณาอยู่แล้ว");
    }

    @Test
    void unknownVendorAccountIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(userAccountRepository.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(unknown, new BookingAppealForm("x")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    // ---------- Admin ตัดสิน ----------

    @Test
    void acceptingClearsTheRightAndTellsTheVendor() {
        BookingAppeal appeal = pendingAppeal();

        BookingAppealView view = service.decide(admin.getId(), appeal.getId(),
                decision(BookingAppealDecision.Decision.ACCEPT));

        assertThat(view.status()).isEqualTo(BookingAppeal.Status.ACCEPTED);
        assertThat(appeal.getDecidedBy()).isSameAs(admin);
        assertThat(appeal.getDecidedAt()).isNotNull();
        assertThat(appeal.getDecisionNote()).isEqualTo("พิจารณาแล้ว");
        assertThat(penalty.isAppealCleared()).isTrue();
        assertThat(penalty.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        verify(penaltyRepository).save(penalty);
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.APPEAL_ACCEPTED);
        assertThat(notice().reason()).isEqualTo("พิจารณาแล้ว");
    }

    @Test
    void rejectingLeavesTheRightBlockedAndTellsTheVendor() {
        BookingAppeal appeal = pendingAppeal();

        service.decide(admin.getId(), appeal.getId(), decision(BookingAppealDecision.Decision.REJECT));

        assertThat(appeal.getStatus()).isEqualTo(BookingAppeal.Status.REJECTED);
        assertThat(penalty.isAppealCleared()).isFalse();
        assertThat(penalty.getStatus()).isEqualTo(VendorPenalty.Status.APPEAL_REQUIRED);
        verify(penaltyRepository, never()).save(any());
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.APPEAL_REJECTED);
    }

    @Test
    void reasonIsRequiredEvenWhenServiceIsCalledDirectly() {
        BookingAppeal appeal = pendingAppeal();

        assertThatThrownBy(() -> service.decide(admin.getId(), appeal.getId(),
                new BookingAppealDecision(BookingAppealDecision.Decision.ACCEPT, "   ")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("เหตุผล");
        assertThat(appeal.getStatus()).isEqualTo(BookingAppeal.Status.PENDING);
    }

    @Test
    void unknownAppealIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(appealRepository.findWithVendorById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(admin.getId(), unknown,
                decision(BookingAppealDecision.Decision.ACCEPT)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void decidedAppealCannotBeDecidedAgain() {
        BookingAppeal appeal = pendingAppeal();
        appeal.setStatus(BookingAppeal.Status.REJECTED);

        assertConflict(() -> service.decide(admin.getId(), appeal.getId(),
                decision(BookingAppealDecision.Decision.ACCEPT)), "พิจารณาแล้ว");
        assertThat(penalty.isAppealCleared()).isFalse();
    }

    @Test
    void acceptingAfterTheRightChangedIsConflictAndKeepsAppealPending() {
        BookingAppeal appeal = pendingAppeal();
        penalty.setStatus(VendorPenalty.Status.BANNED);

        assertConflict(() -> service.decide(admin.getId(), appeal.getId(),
                decision(BookingAppealDecision.Decision.ACCEPT)), "เปลี่ยนไปแล้ว");
        assertThat(appeal.getStatus()).isEqualTo(BookingAppeal.Status.PENDING);
        assertThat(penalty.isAppealCleared()).isFalse();
    }

    @Test
    void acceptingWhenRightIsAlreadyOpenJustClosesTheAppeal() {
        BookingAppeal appeal = pendingAppeal();
        penalty.setStatus(VendorPenalty.Status.ACTIVE);
        penalty.setNoShowCount(1);

        BookingAppealView view = service.decide(admin.getId(), appeal.getId(),
                decision(BookingAppealDecision.Decision.ACCEPT));

        assertThat(view.status()).isEqualTo(BookingAppeal.Status.ACCEPTED);
        assertThat(penalty.isAppealCleared()).isFalse();
        verify(penaltyRepository, never()).save(any());
    }

    @Test
    void locksVendorBeforeAppeal() {
        BookingAppeal appeal = pendingAppeal();

        service.decide(admin.getId(), appeal.getId(), decision(BookingAppealDecision.Decision.REJECT));

        var order = org.mockito.Mockito.inOrder(userAccountRepository, appealRepository);
        order.verify(userAccountRepository).findByIdForUpdate(vendorId);
        order.verify(appealRepository).findByIdForUpdate(appeal.getId());
    }

    // ---------- รายการ / สิทธิ์ของฉัน ----------

    @Test
    void listDefaultsToPendingAndValidatesPaging() {
        BookingAppeal appeal = pendingAppeal();
        when(appealRepository.findByStatus(any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(appeal)));

        BookingAppealPage page = service.list(null, 0, 20);

        assertThat(page.itemList()).hasSize(1);
        verify(appealRepository).findByStatus(eq(BookingAppeal.Status.PENDING), any(Pageable.class));
        for (int[] bad : new int[][]{{-1, 20}, {0, 0}, {0, 101}}) {
            assertThatThrownBy(() -> service.list(null, bad[0], bad[1])).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> service.list(null, Integer.MAX_VALUE, 100)).isInstanceOf(BusinessException.class);
    }

    @Test
    void myRightCarriesTheLatestAppeal() {
        BookingAppeal latest = pendingAppeal();
        when(eligibility.check(eq(vendorId), any())).thenReturn(
                new BookingRight(false, VendorPenalty.Status.APPEAL_REQUIRED, 2, null, "ต้องอุทธรณ์", null));
        when(appealRepository.findFirstByVendor_IdOrderByCreatedAtDesc(vendorId)).thenReturn(Optional.of(latest));

        BookingRight right = service.myRight(vendorId);

        assertThat(right.canBook()).isFalse();
        assertThat(right.noShowCount()).isEqualTo(2);
        assertThat(right.appeal().id()).isEqualTo(latest.getId());
    }

    @Test
    void myRightWithoutAppealHasNone() {
        when(eligibility.check(eq(vendorId), any())).thenReturn(
                new BookingRight(true, VendorPenalty.Status.ACTIVE, 0, null, null, null));
        when(appealRepository.findFirstByVendor_IdOrderByCreatedAtDesc(vendorId)).thenReturn(Optional.empty());

        assertThat(service.myRight(vendorId).appeal()).isNull();
    }

    private BookingAppeal pendingAppeal() {
        BookingAppeal appeal = new BookingAppeal();
        appeal.setId(UUID.randomUUID());
        appeal.setVendor(vendor);
        appeal.setMessage("ขอสิทธิ์คืน");
        appeal.setCreatedAt(LocalDateTime.now());
        when(appealRepository.findWithVendorById(appeal.getId())).thenReturn(Optional.of(appeal));
        when(appealRepository.findByIdForUpdate(appeal.getId())).thenReturn(Optional.of(appeal));
        return appeal;
    }

    private static BookingAppealDecision decision(BookingAppealDecision.Decision value) {
        return new BookingAppealDecision(value, "พิจารณาแล้ว");
    }

    private PenaltyNotice notice() {
        ArgumentCaptor<PenaltyNotice> captor = ArgumentCaptor.forClass(PenaltyNotice.class);
        verify(publisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private static void assertConflict(Runnable call, String message) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(error.getMessage()).contains(message);
        });
    }
}
