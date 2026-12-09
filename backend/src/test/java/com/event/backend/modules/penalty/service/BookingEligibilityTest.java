package com.event.backend.modules.penalty.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookingEligibilityTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    private final VendorPenaltyRepository repository = mock(VendorPenaltyRepository.class);
    private final BookingEligibility eligibility = new BookingEligibility(repository);
    private final UUID vendorId = UUID.randomUUID();

    @Test
    void vendorWithoutRecordCanBook() {
        when(repository.findById(vendorId)).thenReturn(Optional.empty());

        BookingRight right = eligibility.check(vendorId, NOW);

        assertThat(right.canBook()).isTrue();
        assertThat(right.noShowCount()).isZero();
        assertThatCode(() -> eligibility.requireCanBook(vendorId, NOW)).doesNotThrowAnyException();
    }

    @Test
    void vendorWithOneNoShowCanStillBook() {
        row(VendorPenalty.Status.ACTIVE, 1, null);

        BookingRight right = eligibility.check(vendorId, NOW);

        assertThat(right.canBook()).isTrue();
        assertThat(right.noShowCount()).isEqualTo(1);
    }

    @Test
    void vendorNeedingAppealCannotBook() {
        row(VendorPenalty.Status.APPEAL_REQUIRED, 2, null);

        BookingRight right = eligibility.check(vendorId, NOW);

        assertThat(right.canBook()).isFalse();
        assertThat(right.status()).isEqualTo(VendorPenalty.Status.APPEAL_REQUIRED);
        assertThat(right.message()).contains("อุทธรณ์");
        assertThatThrownBy(() -> eligibility.requireCanBook(vendorId, NOW)).isInstanceOfSatisfying(
                BusinessException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getMessage()).contains("อุทธรณ์");
                });
    }

    @Test
    void bannedVendorCannotBookUntilTheEndDate() {
        row(VendorPenalty.Status.BANNED, 3, NOW.plusMonths(3));

        BookingRight right = eligibility.check(vendorId, NOW);

        assertThat(right.canBook()).isFalse();
        assertThat(right.bannedUntil()).isEqualTo(NOW.plusMonths(3));
        assertThat(right.message()).contains("14/03/2027");
        assertThatThrownBy(() -> eligibility.requireCanBook(vendorId, NOW)).isInstanceOfSatisfying(
                BusinessException.class, error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void banThatEndedCanBookEvenBeforeTheJobResetsTheRow() {
        row(VendorPenalty.Status.BANNED, 3, NOW);

        assertThat(eligibility.check(vendorId, NOW).canBook()).isTrue();
        assertThat(eligibility.check(vendorId, NOW).noShowCount()).isZero();
        row(VendorPenalty.Status.BANNED, 3, NOW.plusSeconds(1));
        assertThat(eligibility.check(vendorId, NOW).canBook()).isFalse();
    }

    private void row(VendorPenalty.Status status, int count, LocalDateTime bannedUntil) {
        VendorPenalty row = new VendorPenalty(vendorId, NOW);
        row.setStatus(status);
        row.setNoShowCount(count);
        row.setBannedUntil(bannedUntil);
        when(repository.findById(vendorId)).thenReturn(Optional.of(row));
    }
}
