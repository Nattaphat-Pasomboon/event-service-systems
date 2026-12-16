package com.event.backend.modules.notification.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailSent;
import com.event.backend.modules.notification.dto.NotificationPage;
import com.event.backend.modules.notification.dto.NotificationView;
import com.event.backend.modules.notification.entity.Notification;
import com.event.backend.modules.notification.repository.NotificationRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * แจ้งเตือนบนเว็บ (REQ.md 7.3) ทุกอีเมลที่ MailService ส่งหาผู้ใช้ที่มีบัญชี จะมีแจ้งเตือนบนเว็บคู่กัน
 * เฉพาะของผู้ใช้คนนั้น ผู้ใช้เห็นและอ่านได้เฉพาะของตัวเอง
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    static final int MAX_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final int TITLE_MAX = 255;

    private final NotificationRepository notificationRepository;
    private final UserAccountRepository userAccountRepository;

    /**
     * บันทึกแจ้งเตือนจากอีเมลที่กำลังส่ง ใช้ transaction ของตัวเองเพราะอีเมลมักส่งหลังงานหลัก commit แล้ว
     * ล้มเหลวต้องไม่กระทบการส่งอีเมล จึงจับ error ไว้ที่นี่
     */
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onMailSent(MailSent mail) {
        try {
            if (mail.to() == null || mail.subject() == null || mail.text() == null) {
                return;
            }
            Optional<UserAccount> owner = mail.userId() != null
                    ? userAccountRepository.findById(mail.userId())
                    : userAccountRepository.findByEmail(mail.to().strip().toLowerCase(Locale.ROOT));
            owner.ifPresent(user -> {
                Notification notification = new Notification();
                notification.setUser(user);
                notification.setTitle(mail.subject().length() > TITLE_MAX
                        ? mail.subject().substring(0, TITLE_MAX) : mail.subject());
                notification.setMessage(mail.text());
                notification.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
                notificationRepository.save(notification);
            });
        } catch (RuntimeException failure) {
            log.warn("Recording web notification for '{}' failed", mail.subject(), failure);
        }
    }

    /** unreadOnly = true แสดงเฉพาะที่ยังไม่อ่าน ใหม่สุดก่อน */
    @Transactional(readOnly = true)
    public NotificationPage list(UUID userId, boolean unreadOnly, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        PageRequest request = PageRequest.of(page, size, NEWEST_FIRST);
        Page<Notification> found = unreadOnly
                ? notificationRepository.findByUserIdAndReadAtIsNull(userId, request)
                : notificationRepository.findByUserId(userId, request);
        return new NotificationPage(found.getContent().stream().map(NotificationView::from).toList(),
                page, size, found.getTotalElements(), found.getTotalPages(),
                notificationRepository.countByUserIdAndReadAtIsNull(userId));
    }

    /** อ่านซ้ำได้ ไม่เปลี่ยนเวลาอ่านเดิม ของคนอื่นหรือไม่มีอยู่ตอบ 404 เหมือนกัน */
    @Transactional
    public NotificationView markRead(UUID userId, UUID id) {
        Notification notification = notificationRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการแจ้งเตือน"));
        if (notification.getReadAt() == null) {
            notification.setReadAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        }
        return NotificationView.from(notification);
    }

    /** คืนจำนวนที่เปลี่ยนเป็นอ่านแล้ว */
    @Transactional
    public int markAllRead(UUID userId) {
        return notificationRepository.markAllRead(userId, LocalDateTime.now(BackendApplication.TIME_ZONE));
    }
}
