package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** เรียกผ่าน HTTP โดยไม่มี token กับ MySQL จริง ทุกคำค้นมี token สุ่มจึงไม่ปนกับข้อมูลอื่นในฐานข้อมูล */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@AutoConfigureMockMvc
@Transactional
class EventDiscoveryIntegrationTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    AuthService authService;
    @Autowired
    EntityManager entityManager;

    private final String token = UUID.randomUUID().toString().substring(0, 8);
    private final LocalDate start = LocalDate.now(BackendApplication.TIME_ZONE).plusDays(10);
    private UserAccount organizer;

    @BeforeEach
    void organizer() {
        organizer = account(RegisterRequest.Role.ORGANIZER);
    }

    @Test
    void findsByNameOrPlaceAndFiltersByDateAndCategory() throws Exception {
        event("ตลาด Night " + token, "ลานจอดรถ", "อาหาร" + token, Event.Status.OPEN, start);
        event("งานแฟร์", "ฮอลล์ " + token, "แฟชั่น", Event.Status.OPEN, start.plusDays(20));

        search("q", token).andExpect(jsonPath("$.data.totalElement").value(2));
        search("q", "night " + token).andExpect(jsonPath("$.data.totalElement").value(1));
        search("q", "ฮอลล์ " + token).andExpect(jsonPath("$.data.itemList[0].name").value("งานแฟร์"));
        // % เป็นตัวอักษรธรรมดา ไม่ใช่ wildcard
        search("q", "%" + token).andExpect(jsonPath("$.data.totalElement").value(0));
        search("category", "อาหาร" + token).andExpect(jsonPath("$.data.totalElement").value(1));
        // วันสุดท้ายของงานยังนับว่างานจัดอยู่ วันถัดไปไม่นับ
        mockMvc.perform(get("/events").param("q", token).param("date", start.plusDays(1).toString()))
                .andExpect(jsonPath("$.data.totalElement").value(1));
        mockMvc.perform(get("/events").param("q", token).param("date", start.plusDays(2).toString()))
                .andExpect(jsonPath("$.data.totalElement").value(0));
        mockMvc.perform(get("/events").param("date", "พรุ่งนี้")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/events").param("size", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void hidesEventsThatCannotBeBooked() throws Exception {
        Event draft = event("ร่าง " + token, null, null, Event.Status.DRAFT, start);
        event("ยกเลิก " + token, null, null, Event.Status.CANCELLED, start);
        event("จบแล้ว " + token, null, null, Event.Status.OPEN, start.minusDays(30));
        Event suspended = event("ผู้จัดถูกระงับ " + token, null, null, Event.Status.OPEN, start);

        search("q", token).andExpect(jsonPath("$.data.totalElement").value(1));
        organizer.setStatus(UserAccount.Status.SUSPENDED);
        search("q", token).andExpect(jsonPath("$.data.totalElement").value(0));
        mockMvc.perform(get("/events/" + draft.getId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/events/" + suspended.getId())).andExpect(status().isNotFound());
    }

    @Test
    void countsFreeBoothsAndShowsRefundPolicy() throws Exception {
        Event event = event("นับบูธ " + token, "ลาน", "อาหาร", Event.Status.OPEN, start);
        EventZone front = zone(event, "A", "1500.00");
        EventZone back = zone(event, "B", "900.00");
        EventBooth held = booth(event, front, "A1", EventBooth.Status.AVAILABLE);
        booth(event, front, "A2", EventBooth.Status.AVAILABLE);
        booth(event, front, "A3", EventBooth.Status.AVAILABLE);
        booth(event, front, "A4", EventBooth.Status.DISABLED);
        EventBooth released = booth(event, back, "B1", EventBooth.Status.AVAILABLE);
        booth(event, null, "X1", EventBooth.Status.AVAILABLE);
        booking(event, front, held, Booking.Status.PAID);
        booking(event, front, null, Booking.Status.PENDING_APPROVAL);
        booking(event, back, released, Booking.Status.CANCELLED);
        rule(event, 3, 50);
        rule(event, 7, 100);

        search("q", token)
                .andExpect(jsonPath("$.data.itemList[0].mode").value("MODE_A"))
                .andExpect(jsonPath("$.data.itemList[0].totalBoothCount").value(4))
                .andExpect(jsonPath("$.data.itemList[0].availableBoothCount").value(2))
                .andExpect(jsonPath("$.data.itemList[0].cancellationPolicy[0].daysBefore").value(7))
                .andExpect(jsonPath("$.data.itemList[0].cancellationPolicy[1].refundPercent").value(50));
        mockMvc.perform(get("/events/" + event.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("นับบูธ " + token))
                .andExpect(jsonPath("$.data.availableBoothCount").value(2))
                .andExpect(jsonPath("$.data.cancellationPolicy[0].refundPercent").value(100))
                .andExpect(jsonPath("$.data.zoneList[0].name").value("A"))
                .andExpect(jsonPath("$.data.zoneList[0].price").value(1500.00))
                .andExpect(jsonPath("$.data.zoneList[0].availableBoothCount").value(1))
                .andExpect(jsonPath("$.data.zoneList[1].availableBoothCount").value(1));
    }

    private org.springframework.test.web.servlet.ResultActions search(String name, String value) throws Exception {
        return mockMvc.perform(get("/events").param(name, value)).andExpect(status().isOk());
    }

    private UserAccount account(RegisterRequest.Role role) {
        UUID id = authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com",
                "password123", "ผู้สมัคร", "0800000000", "ร้าน")).account().id();
        return entityManager.find(UserAccount.class, id);
    }

    private Event event(String name, String location, String category, Event.Status status, LocalDate from) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setName(name);
        event.setLocation(location);
        event.setCategory(category);
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStartDate(from);
        event.setEndDate(from.plusDays(1));
        event.setStatus(status);
        entityManager.persist(event);
        return event;
    }

    private EventZone zone(Event event, String name, String price) {
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName(name);
        zone.setPrice(new BigDecimal(price));
        entityManager.persist(zone);
        return zone;
    }

    private EventBooth booth(Event event, EventZone zone, String code, EventBooth.Status status) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(new BigDecimal("2.00"));
        booth.setDepthM(new BigDecimal("2.00"));
        booth.setStatus(status);
        entityManager.persist(booth);
        return booth;
    }

    private void booking(Event event, EventZone zone, EventBooth booth, Booking.Status status) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(account(RegisterRequest.Role.VENDOR));
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setProductCategory("อาหาร");
        booking.setStatus(status);
        booking.setSubmittedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        entityManager.persist(booking);
    }

    private void rule(Event event, int daysBefore, int refundPercent) {
        EventCancellationRule rule = new EventCancellationRule();
        rule.setEvent(event);
        rule.setDaysBefore(daysBefore);
        rule.setRefundPercent(refundPercent);
        entityManager.persist(rule);
    }
}
