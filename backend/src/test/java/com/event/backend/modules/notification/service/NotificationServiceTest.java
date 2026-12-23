package com.event.backend.modules.notification.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailSent;
import com.event.backend.modules.notification.entity.Notification;
import com.event.backend.modules.notification.repository.NotificationRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    private final NotificationRepository notificationRepository = mock(NotificationRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final NotificationService service =
            new NotificationService(notificationRepository, userAccountRepository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    @Test
    void recordsAWebNotificationForAnEmailSentToAnAccount() {
        UserAccount user = new UserAccount();
        when(userAccountRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        service.onMailSent(new MailSent(" A@Example.com ", "หัวข้อ", "เนื้อหา"));

        verify(notificationRepository).save(org.mockito.ArgumentMatchers.argThat((Notification n) ->
                n.getUser() == user && n.getTitle().equals("หัวข้อ") && n.getMessage().equals("เนื้อหา")
                        && n.getReadAt() == null && n.getCreatedAt() != null));
    }

    @Test
    void anExplicitAccountWinsOverTheEmailAddress() {
        UserAccount user = new UserAccount();
        UUID id = UUID.randomUUID();
        when(userAccountRepository.findById(id)).thenReturn(Optional.of(user));

        service.onMailSent(new MailSent("contact@example.com", "หัวข้อ", "เนื้อหา", id));

        verify(userAccountRepository, never()).findByEmail(any());
        verify(notificationRepository).save(org.mockito.ArgumentMatchers.argThat((Notification n) -> n.getUser() == user));
    }

    @Test
    void ignoresEmailToAddressesWithoutAnAccount() {
        when(userAccountRepository.findByEmail("x@example.com")).thenReturn(Optional.empty());

        service.onMailSent(new MailSent("x@example.com", "หัวข้อ", "เนื้อหา"));

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void aStorageFailureNeverEscapesToTheMailSender() {
        when(userAccountRepository.findByEmail("a@example.com")).thenThrow(new IllegalStateException("db down"));

        service.onMailSent(new MailSent("a@example.com", "หัวข้อ", "เนื้อหา"));

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void trimsAVeryLongTitleToTheColumnSize() {
        UserAccount user = new UserAccount();
        when(userAccountRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        service.onMailSent(new MailSent("a@example.com", "ก".repeat(400), "เนื้อหา"));

        verify(notificationRepository).save(org.mockito.ArgumentMatchers.argThat((Notification n) ->
                n.getTitle().length() == 255));
    }

    @Test
    void markReadKeepsTheFirstReadTimeAndHidesOtherUsersNotifications() {
        UUID owner = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        LocalDateTime firstRead = LocalDateTime.of(2026, 1, 1, 9, 0);
        Notification notification = new Notification();
        notification.setReadAt(firstRead);
        notification.setTitle("t");
        notification.setMessage("m");
        when(notificationRepository.findByIdAndUserId(id, owner)).thenReturn(Optional.of(notification));
        when(notificationRepository.findByIdAndUserId(id, UUID.randomUUID())).thenReturn(Optional.empty());

        assertThat(service.markRead(owner, id).readAt()).isEqualTo(firstRead);
        assertThatThrownBy(() -> service.markRead(UUID.randomUUID(), id))
                .isInstanceOf(BusinessException.class).hasMessage("ไม่พบการแจ้งเตือน");
    }

    @Test
    void listRejectsABadPageOrSize() {
        UUID user = UUID.randomUUID();

        assertThatThrownBy(() -> service.list(user, false, -1, 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list(user, false, 0, 0)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.list(user, false, 0, 101)).isInstanceOf(BusinessException.class);
    }
}
