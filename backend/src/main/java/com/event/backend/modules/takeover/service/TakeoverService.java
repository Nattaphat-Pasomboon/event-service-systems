package com.event.backend.modules.takeover.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.takeover.dto.TakeoverView;
import com.event.backend.modules.takeover.entity.EventTakeover;
import com.event.backend.modules.takeover.repository.EventTakeoverRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Admin ดูแลงานแทนผู้จัดงานที่ถูกระงับ (REQ.md ข้อ 6 ในตารางกรณีพิเศษ) ไม่โอนความเป็นเจ้าของงาน
 * <p>
 * endpoint ของผู้จัดงานใช้ตัวเดิม controller เรียก {@code actorFor...} เพื่อรู้ว่าใครเป็น "ผู้จัดงานที่ใช้ตรวจสิทธิ์":
 * ถ้าผู้เรียกเป็นผู้จัดงานก็คือตัวเขาเอง (service เดิมตรวจเจ้าของงานตามเดิม) ถ้าเป็น Admin ต้องมีการดูแลที่ยังเปิดอยู่
 * ของงานนั้น และผู้จัดงานยังถูกระงับอยู่ตอนนี้ ตรวจใหม่ทุกครั้ง ไม่เชื่อสิทธิ์ที่เคยได้ ผ่านแล้วจึงได้ id เจ้าของงานไปใช้
 * ผู้กระทำจริงคือ Admin บันทึกใน Audit Log ทุกครั้ง แยกจากเจ้าของงาน
 */
@Service
@RequiredArgsConstructor
public class TakeoverService {

    private static final List<Event.Status> TAKEOVER_EVENT = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final EventTakeoverRepository takeoverRepository;
    private final EventRepository eventRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final EntityManager entityManager;

    /** เริ่มดูแลงานแทน ทำซ้ำได้ ถ้ากำลังดูแลอยู่คืนรายการเดิม */
    @Transactional
    public TakeoverView start(UUID adminId, UUID eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
        UserAccount organizer = event.getOrganizer();
        if (organizer == null || organizer.getStatus() == UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "ผู้จัดงานยังใช้งานได้ ดูแลงานแทนไม่ได้");
        }
        if (!TAKEOVER_EVENT.contains(event.getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "ดูแลแทนได้เฉพาะงานที่เปิดจองหรือปิดจองแล้ว");
        }
        UserAccount admin = userAccountRepository.getReferenceById(adminId);
        EventTakeover takeover = takeoverRepository.findFirstByEventIdAndAdminIdAndEndedAtIsNull(eventId, adminId)
                .orElseGet(() -> {
                    EventTakeover created = new EventTakeover();
                    created.setEvent(event);
                    created.setAdmin(admin);
                    created.setStartedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
                    takeoverRepository.save(created);
                    auditLogService.recordTakeoverAction(admin, eventId, event.getCode(),
                            AuditLogService.TakeoverAction.TAKEOVER_START, "owner " + organizer.getEmail());
                    return created;
                });
        return new TakeoverView(eventId, event.getCode(), organizer.getId(), organizer.getEmail(),
                takeover.getStartedAt());
    }

    /** เลิกดูแล ไม่มีการดูแลที่เปิดอยู่ตอบ 404 */
    @Transactional
    public void end(UUID adminId, UUID eventId) {
        EventTakeover takeover = takeoverRepository.findFirstByEventIdAndAdminIdAndEndedAtIsNull(eventId, adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่ได้ดูแลงานนี้แทนอยู่"));
        takeover.setEndedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        Event event = takeover.getEvent();
        auditLogService.recordTakeoverAction(takeover.getAdmin(), eventId, event.getCode(),
                AuditLogService.TakeoverAction.TAKEOVER_END, "owner " + event.getOrganizer().getEmail());
    }

    /** รายการที่ไม่ได้ระบุงาน ผู้จัดงานดูของตัวเองได้ Admin ต้องระบุงานที่ดูแลอยู่ */
    public UUID requireOrganizerScope(UUID actorId) {
        if (isAdmin()) {
            throw new BusinessException("Admin ต้องระบุ eventId ของงานที่ดูแลแทน");
        }
        return actorId;
    }

    /** ผู้ที่ใช้ตรวจเจ้าของงาน สำหรับ endpoint ที่ระบุงานตรง ๆ */
    @Transactional
    public UUID actorForEvent(UUID actorId, UUID eventId, String action) {
        return isAdmin() ? authorize(actorId, eventId, action) : actorId;
    }

    @Transactional
    public UUID actorForBooking(UUID actorId, UUID bookingId, String action) {
        return isAdmin() ? authorize(actorId, eventIdOf("select b.event.id from Booking b where b.id = :id", bookingId),
                action) : actorId;
    }

    @Transactional
    public UUID actorForPayment(UUID actorId, UUID paymentId, String action) {
        return isAdmin() ? authorize(actorId, eventIdOf("select i.booking.event.id from Payment p "
                + "join p.invoice i where p.id = :id", paymentId), action) : actorId;
    }

    @Transactional
    public UUID actorForRefund(UUID actorId, UUID refundId, String action) {
        return isAdmin() ? authorize(actorId, eventIdOf("select r.booking.event.id from Refund r where r.id = :id",
                refundId), action) : actorId;
    }

    /** ออกใบแจ้งหนี้ระบุเป็นการจอง ไม่ใช่งาน */
    @Transactional
    public UUID actorForInvoiceOfBooking(UUID actorId, UUID bookingId, String action) {
        return actorForBooking(actorId, bookingId, action);
    }

    private UUID authorize(UUID adminId, UUID eventId, String action) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบข้อมูล"));
        UserAccount organizer = event.getOrganizer();
        boolean allowed = organizer != null && organizer.getStatus() != UserAccount.Status.ACTIVE
                && takeoverRepository.findFirstByEventIdAndAdminIdAndEndedAtIsNull(eventId, adminId).isPresent();
        if (!allowed) {
            throw new BusinessException(HttpStatus.FORBIDDEN,
                    "ต้องเริ่มดูแลงานนี้แทนก่อน และผู้จัดงานต้องยังถูกระงับอยู่");
        }
        auditLogService.recordTakeoverAction(userAccountRepository.getReferenceById(adminId), eventId,
                event.getCode(), AuditLogService.TakeoverAction.TAKEOVER_ACT,
                action + "; owner " + organizer.getEmail());
        return organizer.getId();
    }

    private UUID eventIdOf(String jpql, UUID id) {
        return entityManager.createQuery(jpql, UUID.class).setParameter("id", id).getResultList().stream()
                .findFirst().orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบข้อมูล"));
    }

    /** อ่านจากสิทธิ์ที่ JwtAuthFilter ตั้งไว้ในคำขอนี้ ไม่ต้องถามฐานข้อมูลซ้ำ (บัญชีที่ถูกระงับไม่มีสิทธิ์ใด) */
    public static boolean isAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + UserAccount.Role.ADMIN.name()));
    }
}
