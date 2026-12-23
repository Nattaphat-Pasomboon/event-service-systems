package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UnattachedFileCleanupJobTest {

    private final EncryptedFileStore encryptedFileStore = mock(EncryptedFileStore.class);
    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final ImageStore imageStore = mock(ImageStore.class);
    private final EventRepository eventRepository = mock(EventRepository.class);
    private final VendorProfileRepository vendorProfileRepository = mock(VendorProfileRepository.class);
    private final AppealRepository appealRepository = mock(AppealRepository.class);
    private final UnattachedFileCleanupJob job = new UnattachedFileCleanupJob(encryptedFileStore,
            organizerRequestRepository, imageStore, eventRepository, vendorProfileRepository, appealRepository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void removesExpiredAppealEvidenceThatNoAppealUses() {
        String orphan = FileKeySpace.APPEAL.create(UUID.randomUUID(), "pdf");
        String attached = FileKeySpace.APPEAL.create(UUID.randomUUID(), "png");
        String fresh = FileKeySpace.APPEAL.create(UUID.randomUUID(), "png");
        when(encryptedFileStore.list("appeal/")).thenReturn(List.of(stored(orphan, 25), stored(attached, 100),
                stored(fresh, 1), stored("appeal/AP-0001.pdf", 100)));
        when(appealRepository.findAttachmentKey()).thenReturn(List.of(attached));

        job.removeExpired();

        verify(encryptedFileStore).delete(orphan);
        verify(encryptedFileStore, times(1)).delete(anyString());
    }

    @Test
    void removesExpiredImageThatNoEventUses() {
        String orphan = FileKeySpace.EVENT_IMAGE.create(UUID.randomUUID(), "png");
        String attached = FileKeySpace.EVENT_IMAGE.create(UUID.randomUUID(), "webp");
        when(imageStore.list("event/")).thenReturn(List.of(stored(orphan, 25), stored(attached, 100),
                stored("event/mock/banner.png", 100)));
        when(eventRepository.findImageKey()).thenReturn(List.of(attached));

        job.removeExpired();

        verify(imageStore).delete(orphan);
        verify(imageStore, times(1)).delete(anyString());
    }

    @Test
    void keepsShopImageInUseAndRemovesReplacedOne() {
        String inUse = FileKeySpace.SHOP_IMAGE.create(UUID.randomUUID(), "png");
        String replaced = FileKeySpace.SHOP_IMAGE.create(UUID.randomUUID(), "jpg");
        String justUploaded = FileKeySpace.SHOP_IMAGE.create(UUID.randomUUID(), "webp");
        when(imageStore.list("shop/")).thenReturn(List.of(stored(inUse, 100), stored(replaced, 25),
                stored(justUploaded, 1)));
        when(vendorProfileRepository.findImageKey()).thenReturn(List.of(inUse));

        job.removeExpired();

        verify(imageStore).delete(replaced);
        verify(imageStore, times(1)).delete(anyString());
    }

    @Test
    void removesOnlyExpiredSystemFilesThatNoRequestUses() {
        String orphan = key();
        String recent = key();
        String attached = key();
        when(encryptedFileStore.list("organizer/")).thenReturn(List.of(stored(orphan, 25), stored(recent, 23),
                stored(attached, 100), stored("organizer/mock/id-card.pdf", 100)));
        when(organizerRequestRepository.findDocumentKey()).thenReturn(List.of(attached));

        job.removeExpired();

        verify(encryptedFileStore).delete(orphan);
        verify(encryptedFileStore, times(1)).delete(anyString());
    }

    @Test
    void keepsRemovingAfterOneFileFails() {
        String stuck = key();
        String next = key();
        when(encryptedFileStore.list("organizer/")).thenReturn(List.of(stored(stuck, 25), stored(next, 25)));
        doThrow(new BusinessException(HttpStatus.BAD_GATEWAY, "ลบไฟล์ไม่สำเร็จ"))
                .when(encryptedFileStore).delete(stuck);

        job.removeExpired();

        verify(encryptedFileStore).delete(next);
    }

    private static String key() {
        return FileKeySpace.ORGANIZER_DOCUMENT.create(UUID.randomUUID(), "pdf");
    }

    private static EncryptedFileStore.StoredFile stored(String key, int ageHour) {
        return new EncryptedFileStore.StoredFile(key, Instant.now().minus(ageHour, ChronoUnit.HOURS));
    }
}
