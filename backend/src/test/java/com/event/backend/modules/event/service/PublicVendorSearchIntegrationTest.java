package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.dto.PublicVendor;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class PublicVendorSearchIntegrationTest {

    @Autowired
    PublicVendorSearchService service;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    private Event event;
    private EventZone zone;

    @Test
    void listsOnlyPaidShopsWithTheirBoothAndFiltersByShopNameOrProductCategory() {
        givenEvent();
        booking(booth("A1", 3, 4), "ร้านกาแฟดี", "เครื่องดื่ม", Booking.Status.PAID);
        booking(booth("A2", 5, 6), "ครัวคุณยาย", "อาหารไทย", Booking.Status.PAID);
        booking(booth("A3", 7, 8), "ร้านรอจ่าย", "เครื่องดื่ม", Booking.Status.AWAITING_PAYMENT);
        booking(booth("A4", 9, 9), "ร้านรออนุมัติ", "เครื่องดื่ม", Booking.Status.PENDING_APPROVAL);
        booking(booth("A5", 1, 1), "ร้านถูกยกเลิก", "เครื่องดื่ม", Booking.Status.CANCELLED);
        booth("A6", 2, 2);
        entityManager.flush();

        assertThat(service.search(event.getId(), null)).extracting(PublicVendor::shopName)
                .containsExactly("ร้านกาแฟดี", "ครัวคุณยาย");
        assertThat(service.search(event.getId(), "  กาแฟ ")).singleElement().satisfies(found -> {
            assertThat(found.boothCode()).isEqualTo("A1");
            assertThat(found.zoneName()).isEqualTo("A");
            assertThat(found.posX()).isEqualTo(3);
            assertThat(found.posY()).isEqualTo(4);
            assertThat(found.productCategory()).isEqualTo("เครื่องดื่ม");
        });
        assertThat(service.search(event.getId(), "อาหาร")).extracting(PublicVendor::shopName)
                .containsExactly("ครัวคุณยาย");
        // ร้านที่ยังไม่ชำระเงินต้องไม่โผล่ แม้ประเภทสินค้าตรง
        assertThat(service.search(event.getId(), "เครื่องดื่ม")).extracting(PublicVendor::shopName)
                .containsExactly("ร้านกาแฟดี");
        assertThat(service.search(event.getId(), "ไม่มีร้านนี้")).isEmpty();
    }

    @Test
    void eventWithoutPublishedLayoutOrNotOpenIsNotFound() {
        givenEvent();
        event.setLayoutPublishedAt(null);
        assertThatThrownBy(() -> service.search(event.getId(), null)).isInstanceOf(BusinessException.class);

        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        event.setStatus(Event.Status.DRAFT);
        assertThatThrownBy(() -> service.search(event.getId(), null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.search(UUID.randomUUID(), null)).isInstanceOf(BusinessException.class);
    }

    private void givenEvent() {
        UserAccount organizer = account(RegisterRequest.Role.ORGANIZER, "ผู้จัด");
        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName("งานค้นหาร้าน");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10));
        event.setEndDate(event.getStartDate());
        event.setStatus(Event.Status.OPEN);
        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(event);
        zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
    }

    private EventBooth booth(String code, int x, int y) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        booth.setPosX(x);
        booth.setPosY(y);
        entityManager.persist(booth);
        return booth;
    }

    private void booking(EventBooth booth, String shopName, String category, Booking.Status status) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(account(RegisterRequest.Role.VENDOR, shopName));
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setProductCategory(category);
        booking.setStatus(status);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        booking.setDecidedAt(booking.getSubmittedAt());
        entityManager.persist(booking);
    }

    private UserAccount account(RegisterRequest.Role role, String shopName) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", shopName)).account().id();
        return entityManager.find(UserAccount.class, id);
    }
}
