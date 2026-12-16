package com.event.backend.modules.notification.service;

import com.event.backend.common.mail.MailSent;
import com.event.backend.modules.admin.service.OrganizerDecidedEvent;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.notification.dto.NotificationPage;
import com.event.backend.modules.notification.repository.NotificationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** commit จริง เพราะตัวบันทึกใช้ transaction ของตัวเองและต้องเห็นบัญชีที่ commit แล้ว */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
class NotificationIntegrationTest {

    @Autowired
    AuthService authService;
    @Autowired
    NotificationService service;
    @Autowired
    NotificationRepository repository;
    @Autowired
    ApplicationEventPublisher publisher;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate transaction;

    private final List<UUID> created = new ArrayList<>();

    @AfterEach
    void remove() {
        for (UUID id : created) {
            purge(id);
            jdbc.update("DELETE FROM user_account WHERE id = ?", id.toString());
        }
    }

    @Test
    void anEmailBecomesAWebNotificationThatOnlyItsOwnerSeesAndCanRead() {
        String email = UUID.randomUUID() + "@example.com";
        UUID owner = register(email);
        UUID other = register(UUID.randomUUID() + "@example.com");

        publisher.publishEvent(new MailSent(email, "ผลตรวจสลิป", "ยืนยันแล้ว"));
        publisher.publishEvent(new MailSent(email, "เตือนชำระเงิน", "ครบกำหนดพรุ่งนี้"));
        publisher.publishEvent(new MailSent("nobody-" + email, "ไม่มีบัญชี", "ข้ามไป"));

        NotificationPage page = service.list(owner, false, 0, 20);
        assertThat(page.totalElement()).isEqualTo(2);
        assertThat(page.unreadCount()).isEqualTo(2);
        assertThat(page.itemList()).extracting("title").containsExactlyInAnyOrder("ผลตรวจสลิป", "เตือนชำระเงิน");
        assertThat(service.list(other, false, 0, 20).totalElement()).isZero();

        UUID first = page.itemList().get(0).id();
        assertThat(service.markRead(owner, first).read()).isTrue();
        NotificationPage afterRead = service.list(owner, false, 0, 20);
        assertThat(afterRead.unreadCount()).isEqualTo(1);
        assertThat(service.list(owner, true, 0, 20).itemList()).hasSize(1);

        assertThat(service.markAllRead(owner)).isEqualTo(1);
        assertThat(service.markAllRead(owner)).isZero();
        assertThat(service.list(owner, true, 0, 20).totalElement()).isZero();
        assertThat(service.list(other, false, 0, 20).unreadCount()).isZero();
    }

    @Test
    void theOrganizerDecisionReachesTheApplicantAccountEvenWhenTheContactEmailDiffers() {
        UUID applicant = register(UUID.randomUUID() + "@example.com");
        String contactEmail = UUID.randomUUID() + "@contact.example.com";
        UUID bystander = register(contactEmail);

        // ผ่าน mailer จริงในจังหวะหลัง commit เหมือนตอนใช้งาน
        transaction.executeWithoutResult(status -> publisher.publishEvent(new OrganizerDecidedEvent("ORG-0099",
                "สมชาย", contactEmail, "ร้านตัวอย่าง", true, null, null, applicant)));

        NotificationPage mine = service.list(applicant, false, 0, 20);
        assertThat(mine.totalElement()).isEqualTo(1);
        assertThat(mine.itemList().get(0).title()).contains("ORG-0099");
        assertThat(service.list(bystander, false, 0, 20).totalElement()).isZero();
    }

    @Test
    void deletingAnAccountRemovesItsNotifications() {
        String email = UUID.randomUUID() + "@example.com";
        UUID owner = register(email);
        publisher.publishEvent(new MailSent(email, "หัวข้อ", "เนื้อหา"));
        assertThat(repository.countByUserIdAndReadAtIsNull(owner)).isEqualTo(1);

        purge(owner);
        jdbc.update("DELETE FROM user_account WHERE id = ?", owner.toString());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE user_id = ?", Long.class,
                owner.toString())).isZero();
    }

    /** ลบแถวที่การสมัครสร้างผูกกับบัญชี ก่อนลบบัญชี */
    private void purge(UUID id) {
        jdbc.update("DELETE FROM audit_log WHERE actor_id = ?", id.toString());
        jdbc.update("DELETE FROM vendor_profile WHERE user_id = ?", id.toString());
    }

    private UUID register(String email) {
        UUID id = authService.register(new RegisterRequest(RegisterRequest.Role.VENDOR, email, "password123",
                "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        created.add(id);
        return id;
    }
}
