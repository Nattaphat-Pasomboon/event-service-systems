package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventImageServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EventRepository eventRepository = mock(EventRepository.class);
    private final ImageStore imageStore = mock(ImageStore.class);
    private final EventImageService service =
            new EventImageService(userAccountRepository, eventRepository, imageStore, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID organizerId = UUID.randomUUID();
    private final UserAccount organizer = new UserAccount();
    private final String key = FileKeySpace.EVENT_IMAGE.create(organizerId, "png");

    @BeforeEach
    void approvedOrganizer() {
        organizer.setRole(UserAccount.Role.ORGANIZER);
        organizer.setStatus(UserAccount.Status.ACTIVE);
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        when(userAccountRepository.findById(organizerId)).thenReturn(Optional.of(organizer));
    }

    @Test
    void uploadStoresTheImageUnderTheOrganizer() {
        String stored = service.upload(organizerId, new MockMultipartFile("file", PNG));

        assertThat(FileKeySpace.EVENT_IMAGE.isOwnedBy(stored, organizerId)).isTrue();
        verify(imageStore).put(eq(stored), eq(PNG), eq("image/png"));
    }

    @Test
    void uploadStopsWhenWaitingImageReachTheLimit() {
        List<ImageStore.StoredFile> storedList = IntStream.range(0, UploadPolicy.MAX_UNATTACHED)
                .mapToObj(index -> new ImageStore.StoredFile("k" + index, Instant.now()))
                .toList();
        when(imageStore.list(FileKeySpace.EVENT_IMAGE.prefix(organizerId))).thenReturn(storedList);

        assertThatThrownBy(() -> service.upload(organizerId, new MockMultipartFile("file", PNG)))
                .hasMessage("อัปโหลดไฟล์ครบจำนวนแล้ว กรุณาลองใหม่ภายหลัง");
        verify(imageStore, never()).put(anyString(), any(), anyString());
    }

    @Test
    void imageUsedByAnEventDoesNotCountAgainstTheLimit() {
        List<ImageStore.StoredFile> storedList = IntStream.range(0, UploadPolicy.MAX_UNATTACHED)
                .mapToObj(index -> new ImageStore.StoredFile("k" + index, Instant.now()))
                .toList();
        when(imageStore.list(FileKeySpace.EVENT_IMAGE.prefix(organizerId))).thenReturn(storedList);
        when(eventRepository.findImageKeyByOrganizerId(organizerId)).thenReturn(List.of("k0"));

        String stored = service.upload(organizerId, new MockMultipartFile("file", PNG));

        verify(imageStore).put(stored, PNG, "image/png");
    }

    @Test
    void uploadRejectsNonImage() {
        var pdf = new MockMultipartFile("file", "%PDF-1.7".getBytes());

        assertThatThrownBy(() -> service.upload(organizerId, pdf)).hasMessage("รับเฉพาะรูป JPG, PNG หรือ WebP");
        verify(imageStore, never()).put(anyString(), any(), anyString());
    }

    @Test
    void uploadNeedsAnApprovedActiveOrganizer() {
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.PENDING);
        assertForbidden();
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        assertForbidden();
        organizer.setStatus(UserAccount.Status.ACTIVE);
        organizer.setRole(UserAccount.Role.VENDOR);
        assertForbidden();
    }

    @Test
    void imageOfAnotherOrganizerOrMissingImageCannotBeAttached() {
        String foreign = FileKeySpace.EVENT_IMAGE.create(UUID.randomUUID(), "png");

        assertThatThrownBy(() -> service.requireAttachable(organizerId, foreign))
                .hasMessage("ไม่พบรูป กรุณาอัปโหลดใหม่");
        verify(imageStore, never()).uploadedAt(foreign);
        when(imageStore.uploadedAt(key)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.requireAttachable(organizerId, key))
                .hasMessage("ไม่พบรูป กรุณาอัปโหลดใหม่");
    }

    @Test
    void oldImageIsAttachableOnlyWhenAnEventAlreadyUsesIt() {
        when(imageStore.uploadedAt(key)).thenReturn(Optional.of(Instant.now().minus(48, ChronoUnit.HOURS)));

        assertThatThrownBy(() -> service.requireAttachable(organizerId, key))
                .hasMessage("รูปหมดอายุ กรุณาอัปโหลดใหม่");
        when(eventRepository.findImageKeyByOrganizerId(organizerId)).thenReturn(List.of(key));
        assertThatCode(() -> service.requireAttachable(organizerId, key)).doesNotThrowAnyException();
    }

    @Test
    void urlIsNullWithoutImage() {
        when(imageStore.url(key)).thenReturn("signed");

        assertThat(service.url(null)).isNull();
        assertThat(service.url(key)).isEqualTo("signed");
    }

    private void assertForbidden() {
        assertThatThrownBy(() -> service.upload(organizerId, new MockMultipartFile("file", PNG)))
                .hasMessage("อัปโหลดรูป Event ได้เฉพาะผู้จัดงานที่ได้รับอนุมัติ")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
