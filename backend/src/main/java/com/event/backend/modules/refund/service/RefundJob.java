package com.event.backend.modules.refund.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.mail.MailAlert;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * เตือนผู้จัดงานก่อนครบกำหนดคืนเงิน 2 วันทำการ และเมื่อเลยกำหนด (แจ้งผู้ค้าด้วย) อย่างละครั้งต่อรายการ
 * และส่งสรุปรายการเลยกำหนดให้ Admin วันละฉบับ ผู้จัดงานได้ฉบับเดียวต่อรอบ ไม่ใช่รายการละฉบับ
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefundJob {

    static final int REMIND_BUSINESS_DAY = 2;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RefundRepository refundRepository;
    private final RefundHistoryRepository historyRepository;
    private final UserAccountRepository userAccountRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionOperations transaction;

    @Scheduled(cron = "${app.refund-reminder.cron}", zone = "Asia/Bangkok")
    public void remind() {
        remind(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    @Scheduled(cron = "${app.refund-summary.cron}", zone = "Asia/Bangkok")
    public void summarize() {
        summarize(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    void remind(LocalDateTime now) {
        Map<UUID, List<UUID>> candidate = refundRepository
                .findReminderCandidate(now, BusinessDay.add(now, REMIND_BUSINESS_DAY)).stream()
                .collect(Collectors.groupingBy(RefundRepository.Reminder::organizerId,
                        Collectors.mapping(RefundRepository.Reminder::refundId, Collectors.toList())));
        candidate.forEach((organizerId, ids) -> {
            try {
                // แยก transaction ต่อผู้จัดงาน รายที่พังไม่ลากรายอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> remindOne(ids, now));
            } catch (RuntimeException failure) {
                log.warn("Refund reminder of organizer {} failed", organizerId, failure);
            }
        });
    }

    private void remindOne(List<UUID> ids, LocalDateTime now) {
        List<Refund> soon = new ArrayList<>();
        List<Refund> overdue = new ArrayList<>();
        for (UUID id : ids.stream().sorted().toList()) {
            Refund refund = refundRepository.findByIdForUpdate(id).orElse(null);
            // อาจบันทึกคืนไปแล้ว หรือรอบอื่นแจ้งไปแล้วระหว่างรอล็อก
            if (refund == null || refund.getStatus() != Refund.Status.PENDING) {
                continue;
            }
            if (now.isAfter(refund.getDueAt())) {
                if (refund.getOverdueNotifiedAt() == null) {
                    refund.setOverdueNotifiedAt(now);
                    refund.setRemindedAt(refund.getRemindedAt() == null ? now : refund.getRemindedAt());
                    historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.OVERDUE, null, null, now));
                    overdue.add(refund);
                }
            } else if (refund.getRemindedAt() == null) {
                refund.setRemindedAt(now);
                historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.REMINDED, null, null, now));
                soon.add(refund);
            }
        }
        tellOrganizer(soon, "ใกล้ครบกำหนดคืนเงิน", "กรุณาคืนเงินและแนบหลักฐานในระบบ");
        tellOrganizer(overdue, "เลยกำหนดคืนเงินแล้ว",
                "ระหว่างที่ยังค้างคุณจะส่ง Event ใหม่ไม่ได้ กรุณาคืนเงินและแนบหลักฐานในระบบ");
        for (Refund refund : overdue) {
            UserAccount vendor = refund.getBooking().getVendor();
            eventPublisher.publishEvent(new MailAlert(vendor.getEmail(), vendor.getDisplayName(),
                    "ผู้จัดงานยังไม่บันทึกการคืนเงิน",
                    ("เงินคืน %s บาท ของงาน %s เลยกำหนดแล้ว กรุณาติดต่อผู้จัดงาน "
                            + "หากตกลงกันไม่ได้สามารถร้องเรียนในระบบได้")
                            .formatted(refund.getAmount().toPlainString(),
                                    refund.getBooking().getEvent().getName())));
        }
    }

    private void tellOrganizer(List<Refund> refund, String title, String advice) {
        if (refund.isEmpty()) {
            return;
        }
        UserAccount organizer = refund.get(0).getBooking().getEvent().getOrganizer();
        BigDecimal total = refund.stream().map(Refund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDateTime due = refund.stream().map(Refund::getDueAt).min(LocalDateTime::compareTo).orElseThrow();
        eventPublisher.publishEvent(new MailAlert(organizer.getEmail(), organizer.getDisplayName(), title,
                "มีรายการคืนเงิน %d รายการ รวม %s บาท กำหนดเร็วสุด %s %s".formatted(refund.size(),
                        total.toPlainString(), due.format(DATE), advice)));
    }

    void summarize(LocalDateTime now) {
        transaction.executeWithoutResult(status -> {
            List<RefundRepository.Overdue> overdue = refundRepository.summarizeOverdue(now);
            if (overdue.isEmpty()) {
                return;
            }
            String message = "ผู้จัดงานที่ค้างคืนเงินเกินกำหนด %d ราย: ".formatted(overdue.size())
                    + overdue.stream()
                    .map(item -> "%s (%s) %d รายการ %s บาท ค้างตั้งแต่ %s".formatted(item.organizerName(),
                            item.organizerEmail(), item.refundCount(), item.total().toPlainString(),
                            item.oldestDueAt().format(DATE)))
                    .collect(Collectors.joining("; "));
            for (UserAccount admin : userAccountRepository.findByRole(UserAccount.Role.ADMIN)) {
                eventPublisher.publishEvent(new MailAlert(admin.getEmail(), admin.getDisplayName(),
                        "สรุปการคืนเงินที่เลยกำหนด", message));
            }
        });
    }
}
