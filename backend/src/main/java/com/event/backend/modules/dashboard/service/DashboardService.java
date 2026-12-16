package com.event.backend.modules.dashboard.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.dashboard.dto.DashboardView;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * สรุปตามบทบาท Admin เห็นทั้งระบบ ผู้จัดงานเห็นเฉพาะงานของตัวเอง ผู้ค้าเห็นเฉพาะการจองของตัวเอง (REQ.md 7.1)
 * ตัวเลขทั้งหมดนับสดจากฐานข้อมูลใน transaction อ่านอย่างเดียว ไม่เก็บแคช
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final List<Event.Status> ACTIVE_EVENT =
            List.of(Event.Status.DRAFT, Event.Status.PENDING_APPROVAL, Event.Status.OPEN, Event.Status.CLOSED);
    private static final List<Event.Status> PAYABLE_EVENT = List.of(Event.Status.OPEN, Event.Status.CLOSED);
    private static final List<Booking.Status> BILLED =
            List.of(Booking.Status.AWAITING_PAYMENT, Booking.Status.PAID);

    private final UserAccountRepository userAccountRepository;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public DashboardView of(UUID userId) {
        UserAccount user = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        return switch (user.getRole()) {
            case ADMIN -> new DashboardView(user.getRole(), admin(now), null, null);
            case ORGANIZER -> new DashboardView(user.getRole(), null, organizer(userId, now), null);
            case VENDOR -> new DashboardView(user.getRole(), null, null, vendor(userId, now));
        };
    }

    private DashboardView.Admin admin(LocalDateTime now) {
        Map<UserAccount.Role, Long> role = new EnumMap<>(UserAccount.Role.class);
        for (Object[] row : rows("select u.role, count(u) from UserAccount u group by u.role")) {
            role.put((UserAccount.Role) row[0], (Long) row[1]);
        }
        Map<Event.Status, Long> event = new EnumMap<>(Event.Status.class);
        for (Object[] row : rows("select e.status, count(e) from Event e group by e.status")) {
            event.put((Event.Status) row[0], (Long) row[1]);
        }
        DashboardView.Users users = new DashboardView.Users(role.values().stream().mapToLong(Long::longValue).sum(),
                role.getOrDefault(UserAccount.Role.ORGANIZER, 0L), role.getOrDefault(UserAccount.Role.VENDOR, 0L),
                role.getOrDefault(UserAccount.Role.ADMIN, 0L));
        DashboardView.Events events = new DashboardView.Events(event.values().stream().mapToLong(Long::longValue).sum(),
                event.getOrDefault(Event.Status.PENDING_APPROVAL, 0L), event.getOrDefault(Event.Status.OPEN, 0L));
        DashboardView.Attention attention = new DashboardView.Attention(
                count("select count(r) from Refund r where r.status = :status and r.dueAt < :now",
                        "status", Refund.Status.PENDING, "now", now),
                count("select count(c) from TransactionCase c where c.status in :status",
                        "status", List.of(TransactionCase.Status.OPEN, TransactionCase.Status.ESCALATED)),
                count("select count(a) from Appeal a where a.status = :status", "status", Appeal.Status.PENDING),
                count("select count(p) from Payment p join p.invoice i join i.booking b "
                        + "where p.status = :status and p.adminNotifiedAt is not null "
                        + "and b.status = :booking and b.event.status in :payable",
                        "status", Payment.Status.PENDING, "booking", Booking.Status.AWAITING_PAYMENT,
                        "payable", PAYABLE_EVENT));
        return new DashboardView.Admin(users, events,
                count("select count(r) from OrganizerRequest r where r.status = :status",
                        "status", OrganizerRequest.Status.PENDING),
                count("select count(u) from UserAccount u where u.status = :status",
                        "status", UserAccount.Status.SUSPENDED),
                count("select count(u) from UserAccount u where u.status = :status",
                        "status", UserAccount.Status.BANNED),
                attention);
    }

    private DashboardView.Organizer organizer(UUID organizerId, LocalDateTime now) {
        long total = count("select count(b) from EventBooth b where b.event.organizer.id = :id "
                + "and b.event.status in :active", "id", organizerId, "active", ACTIVE_EVENT);
        long disabled = count("select count(b) from EventBooth b where b.event.organizer.id = :id "
                + "and b.event.status in :active and b.status = :status",
                "id", organizerId, "active", ACTIVE_EVENT, "status", EventBooth.Status.DISABLED);
        long booked = count("select count(b) from EventBooth b where b.event.organizer.id = :id "
                + "and b.event.status in :active and b.status = :status and exists "
                + "(select 1 from Booking k where k.booth = b and k.status in :open)",
                "id", organizerId, "active", ACTIVE_EVENT, "status", EventBooth.Status.AVAILABLE,
                "open", Booking.OPEN_STATUS);
        // โหมด B: การจองระดับโซนที่ยังไม่จัดสรรบูธกินที่ของโซนไว้แล้ว
        long unallocated = count("select count(k) from Booking k where k.event.organizer.id = :id "
                + "and k.event.status in :active and k.status in :open and k.booth is null",
                "id", organizerId, "active", ACTIVE_EVENT, "open", Booking.OPEN_STATUS);
        DashboardView.Booths booths = new DashboardView.Booths(total, booked,
                Math.max(0, total - disabled - booked - unallocated), disabled);

        BigDecimal rent = sum("select coalesce(sum(i.total), 0) from Invoice i join i.booking b "
                + "where b.event.organizer.id = :id and b.status in :billed", "id", organizerId, "billed", BILLED);
        BigDecimal received = sum("select coalesce(sum(p.verifiedAmount), 0) from Payment p join p.invoice i "
                + "join i.booking b where b.event.organizer.id = :id and b.status in :billed",
                "id", organizerId, "billed", BILLED);
        DashboardView.Revenue revenue = new DashboardView.Revenue(rent, received, rent.subtract(received).max(ZERO));

        long open = count("select count(e) from Event e where e.organizer.id = :id and e.status = :status",
                "id", organizerId, "status", Event.Status.OPEN);
        long events = count("select count(e) from Event e where e.organizer.id = :id", "id", organizerId);
        long vendors = count("select count(distinct b.vendor.id) from Booking b where b.event.organizer.id = :id "
                + "and b.status in :open", "id", organizerId, "open", Booking.OPEN_STATUS);
        DashboardView.Todo todo = new DashboardView.Todo(
                count("select count(b) from Booking b where b.event.organizer.id = :id and b.status = :status",
                        "id", organizerId, "status", Booking.Status.PENDING_APPROVAL),
                count("select count(p) from Payment p join p.invoice i join i.booking b "
                        + "where b.event.organizer.id = :id and p.status = :status and b.status = :booking",
                        "id", organizerId, "status", Payment.Status.PENDING, "booking", Booking.Status.AWAITING_PAYMENT),
                count("select count(b) from Booking b where b.event.organizer.id = :id and b.status = :status "
                        + "and b.booth is null", "id", organizerId, "status", Booking.Status.AWAITING_PAYMENT),
                count("select count(r) from Refund r where r.booking.event.organizer.id = :id "
                        + "and r.status = :status", "id", organizerId, "status", Refund.Status.PENDING),
                count("select count(r) from Refund r where r.booking.event.organizer.id = :id "
                        + "and r.status = :status and r.dueAt < :now",
                        "id", organizerId, "status", Refund.Status.PENDING, "now", now));
        return new DashboardView.Organizer(events, open, booths, vendors, revenue, todo);
    }

    private DashboardView.Vendor vendor(UUID vendorId, LocalDateTime now) {
        Map<String, Long> bookings = new LinkedHashMap<>();
        for (Booking.Status status : Booking.Status.values()) {
            bookings.put(status.name(), 0L);
        }
        for (Object[] row : rows("select b.status, count(b) from Booking b where b.vendor.id = :id group by b.status",
                "id", vendorId)) {
            bookings.put(((Booking.Status) row[0]).name(), (Long) row[1]);
        }
        BigDecimal rent = sum("select coalesce(sum(i.total), 0) from Invoice i join i.booking b "
                + "where b.vendor.id = :id and b.status in :billed", "id", vendorId, "billed", BILLED);
        BigDecimal paid = sum("select coalesce(sum(p.verifiedAmount), 0) from Payment p join p.invoice i "
                + "join i.booking b where b.vendor.id = :id and b.status in :billed",
                "id", vendorId, "billed", BILLED);
        long upcoming = count("select count(b) from Booking b where b.vendor.id = :id and b.status = :status "
                + "and b.event.startDate >= :today and b.event.status in :live",
                "id", vendorId, "status", Booking.Status.PAID, "today", now.toLocalDate(),
                "live", List.of(Event.Status.OPEN, Event.Status.CLOSED));
        long slips = count("select count(p) from Payment p join p.invoice i join i.booking b "
                + "where b.vendor.id = :id and p.status = :status and b.status = :booking "
                + "and b.event.status in :payable", "id", vendorId, "status", Payment.Status.PENDING,
                "booking", Booking.Status.AWAITING_PAYMENT, "payable", PAYABLE_EVENT);
        long refunds = count("select count(r) from Refund r where r.booking.vendor.id = :id and r.status = :status",
                "id", vendorId, "status", Refund.Status.PENDING);
        BigDecimal refundAmount = sum("select coalesce(sum(r.amount), 0) from Refund r "
                + "where r.booking.vendor.id = :id and r.status = :status",
                "id", vendorId, "status", Refund.Status.PENDING);
        return new DashboardView.Vendor(bookings, upcoming, paid, rent.subtract(paid).max(ZERO), slips, refunds,
                refundAmount);
    }

    private long count(String jpql, Object... param) {
        return (Long) query(jpql, param).getSingleResult();
    }

    private BigDecimal sum(String jpql, Object... param) {
        // coalesce(sum(decimal), 0) อาจได้ BigDecimal หรือจำนวนเต็ม 0 ขึ้นกับว่ามีแถวหรือไม่
        Number total = (Number) query(jpql, param).getSingleResult();
        return new BigDecimal(total.toString()).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> rows(String jpql, Object... param) {
        return query(jpql, param).getResultList();
    }

    private jakarta.persistence.Query query(String jpql, Object... param) {
        jakarta.persistence.Query query = entityManager.createQuery(jpql);
        for (int index = 0; index < param.length; index += 2) {
            query.setParameter((String) param[index], param[index + 1]);
        }
        return query;
    }
}
