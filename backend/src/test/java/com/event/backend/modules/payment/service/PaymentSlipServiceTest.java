package com.event.backend.modules.payment.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.payment.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.payment.PaymentFixture.PDF;
import static com.event.backend.modules.payment.PaymentFixture.PNG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentSlipServiceTest {

    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final EncryptedFileStore fileStore = mock(EncryptedFileStore.class);
    private final PaymentSlipService service = new PaymentSlipService(paymentRepository, fileStore);

    private final UUID paymentId = UUID.randomUUID();
    private final UUID organizerId = UUID.randomUUID();
    private final UUID vendorId = UUID.randomUUID();

    @Test
    void organizerOfTheEventOpensSlip() {
        access("payment-slip/x/a.png");
        when(fileStore.get("payment-slip/x/a.png")).thenReturn(PNG);

        PaymentSlipService.Slip slip = service.open(organizerId, paymentId);

        assertThat(slip.content()).isEqualTo(PNG);
        assertThat(slip.contentType()).isEqualTo("image/png");
        assertThat(slip.extension()).isEqualTo("png");
    }

    @Test
    void vendorWhoSentTheSlipOpensIt() {
        access("payment-slip/x/a.pdf");
        when(fileStore.get("payment-slip/x/a.pdf")).thenReturn(PDF);

        PaymentSlipService.Slip slip = service.open(vendorId, paymentId);

        assertThat(slip.contentType()).isEqualTo("application/pdf");
        assertThat(slip.extension()).isEqualTo("pdf");
    }

    @Test
    void contentTypeFollowsTheFileContentNotTheKey() {
        access("payment-slip/x/a.png");
        when(fileStore.get("payment-slip/x/a.png")).thenReturn(PDF);

        assertThat(service.open(organizerId, paymentId).contentType()).isEqualTo("application/pdf");
    }

    @Test
    void anyoneElseGetsNotFoundWithoutTouchingStorage() {
        access("payment-slip/x/a.png");

        assertThatThrownBy(() -> service.open(UUID.randomUUID(), paymentId))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(fileStore);
    }

    @Test
    void unknownPaymentIsNotFound() {
        when(paymentRepository.findSlipAccess(paymentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.open(organizerId, paymentId))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(fileStore);
    }

    @Test
    void unreadableStoredContentIsBadGateway() {
        access("payment-slip/x/a.png");
        when(fileStore.get("payment-slip/x/a.png")).thenReturn("hello".getBytes());

        assertThatThrownBy(() -> service.open(organizerId, paymentId))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    private void access(String key) {
        when(paymentRepository.findSlipAccess(paymentId))
                .thenReturn(Optional.of(new PaymentRepository.SlipAccess(key, vendorId, organizerId)));
    }
}
