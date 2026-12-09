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
    private final OrganizerProfileService service = new OrganizerProfileService(repository);
    private final UUID organizerId = UUID.randomUUID();

    @Test
    void organizerWithoutProfileIsNotVatRegistered() {
        assertThat(service.get(organizerId)).isEqualTo(new OrganizerProfileView(false, null));
    }

    @Test
    void storedProfileIsReturned() {
        OrganizerProfile profile = new OrganizerProfile(organizerId);
        profile.setVatRegistered(true);
        profile.setTaxId("1234567890123");
        when(repository.findById(organizerId)).thenReturn(Optional.of(profile));

        assertThat(service.get(organizerId)).isEqualTo(new OrganizerProfileView(true, "1234567890123"));
    }

    @Test
    void firstUpdateCreatesProfile() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        OrganizerProfileView result = service.update(organizerId, new OrganizerProfileForm(true, "1234567890123"));

        assertThat(result).isEqualTo(new OrganizerProfileView(true, "1234567890123"));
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

        OrganizerProfileView result = service.update(organizerId, new OrganizerProfileForm(false, null));

        assertThat(result).isEqualTo(new OrganizerProfileView(false, null));
        assertThat(profile.isVatRegistered()).isFalse();
        assertThat(profile.getTaxId()).isNull();
    }

    @Test
    void vatRegistrationNeedsTaxId() {
        assertThatThrownBy(() -> service.update(organizerId, new OrganizerProfileForm(true, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("ผู้จัดงานที่จด VAT ต้องระบุเลขผู้เสียภาษี");
        verify(repository, never()).save(any());
    }
}
