package com.event.backend.modules.invoice.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.invoice.dto.OrganizerProfileView;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrganizerProfileServiceTest {

    private final OrganizerProfileRepository repository = mock(OrganizerProfileRepository.class);
    private final com.event.backend.modules.user.repository.UserAccountRepository userRepository =
            mock(com.event.backend.modules.user.repository.UserAccountRepository.class);
    private final com.event.backend.modules.audit.service.AuditLogService auditLogService =
            mock(com.event.backend.modules.audit.service.AuditLogService.class);
    private final org.springframework.context.ApplicationEventPublisher publisher =
            mock(org.springframework.context.ApplicationEventPublisher.class);
    private final OrganizerProfileService service =
            new OrganizerProfileService(repository, userRepository, auditLogService, publisher);
    private final UUID organizerId = UUID.randomUUID();

    @Test
    void blankFieldsCountAsNotFilledIn() {
        assertThat(new OrganizerProfileForm(false, "", " ", "", "", " 0812345678 "))
                .isEqualTo(new OrganizerProfileForm(false, null, null, null, null, "0812345678"));
    }

    @Test
    void changingTheReceivingAccountIsLoggedAndTheOwnerIsTold() {
        com.event.backend.modules.user.entity.UserAccount organizer =
                new com.event.backend.modules.user.entity.UserAccount();
        organizer.setEmail("organizer@example.com");
        when(userRepository.findById(organizerId)).thenReturn(Optional.of(organizer));
        OrganizerProfile profile = new OrganizerProfile(organizerId);
        profile.setPromptPayId("0812345678");
        when(repository.findById(organizerId)).thenReturn(Optional.of(profile));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
        OrganizerProfileForm form = new OrganizerProfileForm(false, null, null, null, null, "0999995678");

        service.update(organizerId, form);
        service.update(organizerId, form);

        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        verify(auditLogService).recordProfileAction(org.mockito.ArgumentMatchers.eq(organizer),
                org.mockito.ArgumentMatchers.eq(organizerId), org.mockito.ArgumentMatchers.eq(
                        com.event.backend.modules.audit.service.AuditLogService.ProfileAction.PAYMENT_CHANNEL_CHANGE),
                detail.capture());
        assertThat(detail.getValue()).contains("5678").doesNotContain("0812345678", "0999995678");
        verify(publisher).publishEvent(any(PaymentChannelNotice.class));
    }

    @Test
    void organizerWithoutProfileIsNotVatRegistered() {
        assertThat(service.get(organizerId)).isEqualTo(new OrganizerProfileView(false, null, null, null, null, null));
    }

    @Test
    void storedProfileIsReturned() {
        OrganizerProfile profile = new OrganizerProfile(organizerId);
        profile.setVatRegistered(true);
        profile.setTaxId("1234567890123");
        when(repository.findById(organizerId)).thenReturn(Optional.of(profile));

        assertThat(service.get(organizerId)).isEqualTo(new OrganizerProfileView(true, "1234567890123", null, null, null, null));
    }

    @Test
    void firstUpdateCreatesProfile() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        OrganizerProfileView result = service.update(organizerId,
                new OrganizerProfileForm(true, "1234567890123", null, null, null, null));

        assertThat(result).isEqualTo(new OrganizerProfileView(true, "1234567890123", null, null, null, null));
        ArgumentCaptor<OrganizerProfile> saved = ArgumentCaptor.forClass(OrganizerProfile.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(organizerId);
    }

    @Test
    void updateChangesExistingProfileAndCanTurnVatOff() {
        OrganizerProfile profile = new OrganizerProfile(organizerId);
        profile.setVatRegistered(true);
        profile.setTaxId("1234567890123");
        when(repository.findById(organizerId)).thenReturn(Optional.of(profile));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        OrganizerProfileView result = service.update(organizerId, new OrganizerProfileForm(false, null, null, null, null, null));

        assertThat(result).isEqualTo(new OrganizerProfileView(false, null, null, null, null, null));
        assertThat(profile.isVatRegistered()).isFalse();
        assertThat(profile.getTaxId()).isNull();
    }

    @Test
    void vatRegistrationNeedsTaxId() {
        assertThatThrownBy(() -> service.update(organizerId, new OrganizerProfileForm(true, null, null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("ผู้จัดงานที่จด VAT ต้องระบุเลขผู้เสียภาษี");
        verify(repository, never()).save(any());
    }
}
