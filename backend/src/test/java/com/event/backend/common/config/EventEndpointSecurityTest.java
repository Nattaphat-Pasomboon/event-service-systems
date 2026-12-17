package com.event.backend.common.config;

import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.service.AccountStatusService;
import com.event.backend.modules.admin.service.AdminAppealService;
import com.event.backend.modules.admin.service.AppealAttachmentDownloadService;
import com.event.backend.modules.admin.service.AppealSubmissionService;
import com.event.backend.modules.admin.service.MyAppealService;
import com.event.backend.modules.admin.service.AppealDecisionService;
import com.event.backend.modules.admin.service.EventDecisionService;
import com.event.backend.modules.admin.service.AdminAuditLogService;
import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.service.EventDraftService;
import com.event.backend.modules.event.service.EventLifecycleService;
import com.event.backend.modules.event.service.EventSubmissionService;
import com.event.backend.modules.event.service.PublicVendorSearchService;
import com.event.backend.modules.organizer.service.FileUploadService;
import com.event.backend.modules.organizer.service.OrganizerRequestStatusService;
import com.event.backend.modules.checkin.service.AttendanceService;
import com.event.backend.modules.checkin.service.CheckinService;
import com.event.backend.modules.penalty.service.BookingAppealService;
import com.event.backend.modules.event.service.EventCancellationService;
import com.event.backend.modules.refund.service.RefundCaseService;
import com.event.backend.modules.refund.service.RefundService;
import com.event.backend.modules.refund.service.RefundViewSlipService;
import com.event.backend.modules.payment.service.PaymentService;
import com.event.backend.modules.payment.service.PaymentSlipService;
import com.event.backend.modules.refund.service.RefundSlipService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ยืนยันกฎสิทธิ์ใน SecurityConfig ของ endpoint ที่ไม่ได้อยู่ใต้ /admin */
@SpringBootTest(properties = {"app.jwt.secret=test-secret-key-that-is-at-least-32-bytes",
        "app.file-encryption.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@AutoConfigureMockMvc
class EventEndpointSecurityTest {

    @MockitoBean
    private com.event.backend.modules.invoice.service.InvoiceQueryService invoiceQueryService;
    @MockitoBean
    private com.event.backend.modules.checkin.service.CheckinTokenService checkinTokenService;
    @MockitoBean
    private com.event.backend.modules.booking.service.BookingCancellationService bookingCancellationService;

    @MockitoBean
    private com.event.backend.modules.event.service.FloorPlanService floorPlanService;
    @MockitoBean
    private com.event.backend.modules.booking.service.BoothBookingService boothBookingService;

    @MockitoBean
    private com.event.backend.modules.event.service.EventDiscoveryService eventDiscoveryService;

    private static final String APPROVE_BODY = "{\"decision\":\"APPROVE\"}";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JwtService jwtService;
    @MockitoBean
    UserAccountRepository userAccountRepository;
    @MockitoBean
    EventDecisionService eventDecisionService;
    @MockitoBean
    EventSubmissionService eventSubmissionService;
    @MockitoBean
    AccountStatusService accountStatusService;

    @MockitoBean
    AppealDecisionService appealDecisionService;
    @MockitoBean
    AdminAppealService adminAppealService;
    @MockitoBean
    PublicVendorSearchService publicVendorSearchService;
    @MockitoBean
    EventLifecycleService eventLifecycleService;
    @MockitoBean
    com.event.backend.modules.dashboard.service.DashboardService dashboardService;
    @MockitoBean
    com.event.backend.modules.notification.service.NotificationService notificationService;
    @MockitoBean
    com.event.backend.modules.report.service.RevenueReportService revenueReportService;
    @MockitoBean
    AppealSubmissionService appealSubmissionService;
    @MockitoBean
    MyAppealService myAppealService;
    @MockitoBean
    AppealAttachmentDownloadService appealAttachmentDownloadService;

    @MockitoBean
    RefundSlipService refundSlipService;

    @MockitoBean
    AdminAuditLogService adminAuditLogService;

    @MockitoBean
    FileUploadService fileUploadService;

    @MockitoBean
    OrganizerRequestStatusService organizerRequestStatusService;

    @MockitoBean
    EventDraftService eventDraftService;

    @MockitoBean
    CheckinService checkinService;

    @MockitoBean
    AttendanceService attendanceService;

    @MockitoBean
    BookingAppealService bookingAppealService;

    @MockitoBean
    EventCancellationService eventCancellationService;

    @MockitoBean
    RefundService refundService;

    @MockitoBean
    com.event.backend.modules.user.service.VendorProfileService vendorProfileService;

    @MockitoBean
    RefundCaseService refundCaseService;

    @MockitoBean
    RefundViewSlipService refundViewSlipService;

    @MockitoBean
    PaymentService paymentService;

    @MockitoBean
    PaymentSlipService paymentSlipService;

    private final UUID eventId = UUID.randomUUID();

    @Test
    void approvalIsAllowedOnlyForAdmin() throws Exception {
        when(eventDecisionService.decide(any(), any(), any())).thenReturn(
                new EventApprovalResponse(eventId, "EV-0021", Event.Status.OPEN, LocalDateTime.now()));

        approve(null).andExpect(status().isUnauthorized());
        approve(tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
        approve(tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isForbidden());
        approve(tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isOk());
    }

    @Test
    void submissionIsAllowedOnlyForOrganizer() throws Exception {
        when(eventSubmissionService.submit(any(), any())).thenReturn(new EventSubmissionResponse(
                eventId, "EV-0021", Event.Status.PENDING_APPROVAL, LocalDateTime.now(), LocalDateTime.now()));

        submit(null).andExpect(status().isUnauthorized());
        submit(tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
        submit(tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isForbidden());
        submit(tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isOk());
    }

    @Test
    void suspendAndReactivateAreAllowedOnlyForActiveAdmin() throws Exception {
        for (String path : new String[]{"/users/{id}/suspend", "/users/{id}/reactivate"}) {
            accountAction(path, null).andExpect(status().isUnauthorized());
            accountAction(path, tokenOf(UserAccount.Role.VENDOR)).andExpect(status().isForbidden());
            accountAction(path, tokenOf(UserAccount.Role.ORGANIZER)).andExpect(status().isForbidden());
            accountAction(path, tokenOf(UserAccount.Role.ADMIN)).andExpect(status().isOk());
        }
    }

    @Test
    void appealReviewIsAllowedOnlyForAdmin() throws Exception {
        String vendor = tokenOf(UserAccount.Role.VENDOR);
        String organizer = tokenOf(UserAccount.Role.ORGANIZER);
        String admin = tokenOf(UserAccount.Role.ADMIN);
        var requestList = java.util.List.<java.util.function.Supplier<MockHttpServletRequestBuilder>>of(
                () -> get("/appeals"),
                // Spring MVC ใช้ handler ของ GET ตอบ HEAD ด้วย จึงต้องกันสิทธิ์เท่ากัน
                () -> head("/appeals"),
                () -> head("/appeals/{id}/attachment-url", eventId),
                () -> get("/appeals/{id}", eventId),
                () -> get("/appeals/{id}/attachment-url", eventId),
                () -> get("/appeals/{id}/attachments/{attachmentId}", eventId, eventId),
                () -> patch("/appeals/{id}", eventId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"test\"}"));
        for (var request : requestList) {
            mockMvc.perform(request.get()).andExpect(status().isUnauthorized());
            for (String token : new String[]{vendor, organizer}) {
                mockMvc.perform(request.get().header("Authorization", "Bearer " + token))
                        .andExpect(status().isForbidden());
            }
        }
        mockMvc.perform(get("/appeals").header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
        mockMvc.perform(requestList.getLast().get().header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
    }

    @Test
    void suspendedAccountsCanAppealAndTrackTheirOwnAppeals() throws Exception {
        var evidence = new org.springframework.mock.web.MockMultipartFile("files", "a.pdf", "application/pdf",
                new byte[]{1});
        for (UserAccount.Status blocked : new UserAccount.Status[]{UserAccount.Status.SUSPENDED,
                UserAccount.Status.BANNED}) {
            String token = tokenOf(UserAccount.Role.VENDOR, blocked);
            mockMvc.perform(multipart("/appeals").file(evidence).param("reason", "ขออุทธรณ์")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/me/appeals").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(multipart("/appeals").file(evidence).param("reason", "ขออุทธรณ์"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/me/appeals")).andExpect(status().isUnauthorized());
    }

    @Test
    void suspendedOrganizerCanStillUploadRefundSlip() throws Exception {
        String suspended = tokenOf(UserAccount.Role.ORGANIZER, UserAccount.Status.SUSPENDED);
        var file = new MockMultipartFile("file", "slip.pdf", "application/pdf", new byte[]{1});

        mockMvc.perform(multipart("/disputes/{id}/refund-slip", eventId).file(file))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/disputes/{id}/refund-slip", eventId).file(file)
                        .header("Authorization", "Bearer " + suspended))
                .andExpect(status().isOk());
    }

    /** ผู้จัดงานที่ยังไม่อนุมัติไม่มี authority จึงต้องเปิดแบบ authenticated แล้วให้ service ตรวจเอง */
    @Test
    void organizerFileUploadNeedsOnlySignIn() throws Exception {
        var file = new MockMultipartFile("file", "id.pdf", "application/pdf", new byte[]{1});
        String withoutAuthority = tokenOf(UserAccount.Role.ORGANIZER, UserAccount.Status.SUSPENDED);

        mockMvc.perform(multipart("/files").file(file)).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/files").file(file).header("Authorization", "Bearer " + withoutAuthority))
                .andExpect(status().isOk());
    }

    /** ผู้สมัครที่รออนุมัติหรือถูกปฏิเสธยังไม่มี authority แต่ต้องดูสถานะคำขอของตัวเองได้ */
    @Test
    void organizerRequestStatusNeedsOnlySignIn() throws Exception {
        String withoutAuthority = tokenOf(UserAccount.Role.ORGANIZER, UserAccount.Status.SUSPENDED);

        mockMvc.perform(get("/organizer-requests/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/organizer-requests/me").header("Authorization", "Bearer " + withoutAuthority))
                .andExpect(status().isOk());
    }

    @Test
    void creatingAndEditingEventIsForOrganizerOnly() throws Exception {
        String admin = tokenOf(UserAccount.Role.ADMIN);
        String organizer = tokenOf(UserAccount.Role.ORGANIZER);

        for (var request : List.of(post("/events"), patch("/events/{id}", eventId))) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"งาน\"}");
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"งาน\"}")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
        mockMvc.perform(patch("/events/{id}", eventId).contentType(MediaType.APPLICATION_JSON).content("{}")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden());
        mockMvc.perform(post("/events").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"งาน\"}")
                .header("Authorization", "Bearer " + organizer)).andExpect(status().isOk());
        mockMvc.perform(patch("/events/{id}", eventId).contentType(MediaType.APPLICATION_JSON).content("{}")
                .header("Authorization", "Bearer " + organizer)).andExpect(status().isOk());
    }

    @Test
    void boothLayoutIsForOrganizerOnly() throws Exception {
        String vendor = tokenOf(UserAccount.Role.VENDOR);
        String organizer = tokenOf(UserAccount.Role.ORGANIZER);
        UUID itemId = UUID.randomUUID();

        for (var method : List.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT,
                HttpMethod.PATCH, HttpMethod.DELETE)) {
            for (String path : List.of("zones", "zones/" + itemId, "booths", "booths/" + itemId, "layout")) {
                mockMvc.perform(request(method, "/events/{id}/" + path, eventId)
                        .header("Authorization", "Bearer " + vendor)).andExpect(status().isForbidden());
            }
        }
        mockMvc.perform(post("/events/{id}/publish", eventId).header("Authorization", "Bearer " + vendor))
                .andExpect(status().isForbidden());
        // ผ่านด่านสิทธิ์แล้วไปถึง service ซึ่งไม่พบ Event ที่สุ่มขึ้นมา
        mockMvc.perform(get("/events/{id}/zones", eventId).header("Authorization", "Bearer " + organizer))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/events/{id}/publish", eventId).header("Authorization", "Bearer " + organizer))
                .andExpect(status().isNotFound());
    }

    @Test
    void organizerEventListIsForOrganizerOnly() throws Exception {
        for (UserAccount.Role role : List.of(UserAccount.Role.VENDOR, UserAccount.Role.ADMIN)) {
            mockMvc.perform(get("/organizer/events").header("Authorization", "Bearer " + tokenOf(role)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/organizer/events")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isOk());
    }

    @Test
    void bookingReviewIsForOrganizerOnly() throws Exception {
        String vendor = tokenOf(UserAccount.Role.VENDOR);
        String organizer = tokenOf(UserAccount.Role.ORGANIZER);
        UUID bookingId = UUID.randomUUID();
        String body = "{\"decision\":\"APPROVE\"}";

        mockMvc.perform(get("/events/{id}/bookings", eventId).header("Authorization", "Bearer " + vendor))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/bookings/{id}", bookingId).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + vendor)).andExpect(status().isForbidden());
        // ผ่านด่านสิทธิ์แล้วไปถึง service ซึ่งไม่พบข้อมูลที่สุ่มขึ้นมา
        mockMvc.perform(get("/events/{id}/bookings", eventId).header("Authorization", "Bearer " + organizer))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/bookings/{id}", bookingId).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + organizer)).andExpect(status().isNotFound());
    }

    @Test
    void bookingAllocationIsForOrganizerOnly() throws Exception {
        String body = "{\"boothId\":\"" + UUID.randomUUID() + "\"}";
        String path = "/bookings/" + UUID.randomUUID() + "/allocate";

        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        // ผ่านด่านสิทธิ์แล้วไปถึง service ซึ่งไม่พบข้อมูลที่สุ่มขึ้นมา
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isNotFound());
    }

    @Test
    void invoiceIssuingIsForOrganizerOnly() throws Exception {
        String body = "{\"bookingId\":\"" + UUID.randomUUID() + "\"}";

        mockMvc.perform(post("/invoices").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/invoices").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        // ผ่านด่านสิทธิ์แล้วไปถึง service ซึ่งไม่พบข้อมูลที่สุ่มขึ้นมา
        mockMvc.perform(post("/invoices").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isNotFound());
    }

    @Test
    void checkInAndAttendanceAreForOrganizerOnly() throws Exception {
        String checkin = "/events/" + UUID.randomUUID() + "/checkin";
        String attendance = "/events/" + UUID.randomUUID() + "/attendance";
        String body = "{\"qrToken\":\"abc\"}";

        mockMvc.perform(post(checkin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(attendance)).andExpect(status().isUnauthorized());
        for (UserAccount.Role other : new UserAccount.Role[]{UserAccount.Role.VENDOR}) {
            String bearer = "Bearer " + tokenOf(other);
            mockMvc.perform(post(checkin).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
            mockMvc.perform(get(attendance).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        String organizer = "Bearer " + tokenOf(UserAccount.Role.ORGANIZER);
        mockMvc.perform(post(checkin).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", organizer)).andExpect(status().isOk());
        mockMvc.perform(get(attendance).header("Authorization", organizer)).andExpect(status().isOk());
        // HEAD ต้องไม่หลุดไปถึง handler ของ GET โดยไม่ผ่านการตรวจสิทธิ์
        mockMvc.perform(head(attendance)).andExpect(status().isUnauthorized());
        // Admin ผ่านด่านสิทธิ์ แต่ต้องมีการดูแลแทนของงานนั้น (งานสุ่มนี้ไม่มี จึงไม่พบ)
        String admin = "Bearer " + tokenOf(UserAccount.Role.ADMIN);
        mockMvc.perform(post(checkin).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", admin)).andExpect(status().isNotFound());
        mockMvc.perform(get(attendance).header("Authorization", admin)).andExpect(status().isNotFound());
    }

    @Test
    void markingAttendanceIsForOrganizerOnly() throws Exception {
        String path = "/events/" + UUID.randomUUID() + "/attendance/" + UUID.randomUUID();
        String body = "{\"status\":\"EXCUSED\"}";

        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        for (UserAccount.Role other : new UserAccount.Role[]{UserAccount.Role.VENDOR}) {
            mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", "Bearer " + tokenOf(other))).andExpect(status().isForbidden());
        }
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isOk());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ADMIN))).andExpect(status().isNotFound());
    }

    @Test
    void bookingRightAndAppealAreForVendorOnly() throws Exception {
        String appeal = "{\"message\":\"ขอสิทธิ์คืน\"}";

        mockMvc.perform(get("/vendor/booking-right")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/vendor/booking-appeals").contentType(MediaType.APPLICATION_JSON).content(appeal))
                .andExpect(status().isUnauthorized());
        for (UserAccount.Role other : new UserAccount.Role[]{UserAccount.Role.ORGANIZER, UserAccount.Role.ADMIN}) {
            String bearer = "Bearer " + tokenOf(other);
            mockMvc.perform(get("/vendor/booking-right").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/vendor/booking-appeals").contentType(MediaType.APPLICATION_JSON).content(appeal)
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        String vendor = "Bearer " + tokenOf(UserAccount.Role.VENDOR);
        mockMvc.perform(get("/vendor/booking-right").header("Authorization", vendor)).andExpect(status().isOk());
        mockMvc.perform(post("/vendor/booking-appeals").contentType(MediaType.APPLICATION_JSON).content(appeal)
                .header("Authorization", vendor)).andExpect(status().isOk());
    }

    @Test
    void decidingBookingAppealsIsForAdminOnly() throws Exception {
        String path = "/admin/booking-appeals/" + UUID.randomUUID();
        String body = "{\"decision\":\"ACCEPT\",\"reason\":\"ok\"}";

        mockMvc.perform(get("/admin/booking-appeals")).andExpect(status().isUnauthorized());
        for (UserAccount.Role other : new UserAccount.Role[]{UserAccount.Role.VENDOR, UserAccount.Role.ORGANIZER}) {
            String bearer = "Bearer " + tokenOf(other);
            mockMvc.perform(get("/admin/booking-appeals").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        String admin = "Bearer " + tokenOf(UserAccount.Role.ADMIN);
        mockMvc.perform(get("/admin/booking-appeals").header("Authorization", admin)).andExpect(status().isOk());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void cancellingEventAndRecordingRefundAreForOrganizerOnly() throws Exception {
        String cancel = "/events/" + UUID.randomUUID() + "/cancel";
        String complete = "/refunds/" + UUID.randomUUID() + "/complete";
        String body = "{\"reason\":\"น้ำท่วม\"}";

        mockMvc.perform(post(cancel).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart(complete).file("file", new byte[]{1})).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/organizer/refunds")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/refunds/" + UUID.randomUUID() + "/slip")).andExpect(status().isUnauthorized());
        for (UserAccount.Role other : new UserAccount.Role[]{UserAccount.Role.VENDOR, UserAccount.Role.ADMIN}) {
            String bearer = "Bearer " + tokenOf(other);
            if (other == UserAccount.Role.VENDOR) {
                mockMvc.perform(post(cancel).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("Authorization", bearer)).andExpect(status().isForbidden());
            } else {
                // Admin ผ่านด่านสิทธิ์ ต้องมีการดูแลแทนของงานนั้น (งานสุ่มนี้ไม่มี จึงไม่พบ)
                mockMvc.perform(post(cancel).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("Authorization", bearer)).andExpect(status().isNotFound());
            }
            mockMvc.perform(get("/organizer/refunds").header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }
        String organizer = "Bearer " + tokenOf(UserAccount.Role.ORGANIZER);
        mockMvc.perform(post(cancel).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", organizer)).andExpect(status().isOk());
        mockMvc.perform(post(cancel).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  \"}")
                .header("Authorization", organizer)).andExpect(status().isBadRequest());
        mockMvc.perform(multipart(complete).file("file", new byte[]{1}).header("Authorization", organizer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/organizer/refunds").header("Authorization", organizer)).andExpect(status().isOk());
        mockMvc.perform(get("/vendor/refunds").header("Authorization", organizer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/vendor/refunds").header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
    }

    @Test
    void refundTrackingEndpointsFollowRoles() throws Exception {
        String one = "/refunds/" + UUID.randomUUID();
        MockMultipartFile slip = new MockMultipartFile("proofSlip", new byte[]{1});
        String complaint = "{\"detail\":\"ยังไม่ได้เงิน\"}";
        mockMvc.perform(get("/refunds")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/refunds/export")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(one + "/history")).andExpect(status().isUnauthorized());
        String organizer = "Bearer " + tokenOf(UserAccount.Role.ORGANIZER);
        String vendor = "Bearer " + tokenOf(UserAccount.Role.VENDOR);
        String admin = "Bearer " + tokenOf(UserAccount.Role.ADMIN);
        for (String bearer : new String[]{organizer, vendor, admin}) {
            mockMvc.perform(get("/refunds").header("Authorization", bearer)).andExpect(status().isOk());
        }
        // บันทึกคืนเงินต้องแค่ล็อกอิน ผู้จัดงานที่ถูกระงับยังทำได้ ความเป็นเจ้าของตรวจใน service
        mockMvc.perform(multipart(HttpMethod.PATCH, one).file(slip).param("status", "REFUNDED"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart(HttpMethod.PATCH, one).file(slip).param("status", "REFUNDED")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER, UserAccount.Status.SUSPENDED)))
                .andExpect(status().isOk());
        mockMvc.perform(multipart(HttpMethod.PATCH, one).file(slip).param("status", "REFUNDED")
                .header("Authorization", organizer)).andExpect(status().isOk());
        mockMvc.perform(multipart(HttpMethod.PATCH, one).file(slip).param("status", "PENDING")
                .header("Authorization", organizer)).andExpect(status().isBadRequest());
        mockMvc.perform(multipart(HttpMethod.PATCH, one).param("status", "REFUNDED")
                .header("Authorization", organizer)).andExpect(status().isBadRequest());
        mockMvc.perform(post(one + "/complaint").contentType(MediaType.APPLICATION_JSON).content(complaint)
                .header("Authorization", organizer)).andExpect(status().isForbidden());
        mockMvc.perform(post(one + "/complaint").contentType(MediaType.APPLICATION_JSON).content(complaint)
                .header("Authorization", vendor)).andExpect(status().isOk());
        mockMvc.perform(post(one + "/complaint").contentType(MediaType.APPLICATION_JSON).content("{\"detail\":\" \"}")
                .header("Authorization", vendor)).andExpect(status().isBadRequest());
    }

    @Test
    void shopProfileIsForActiveVendorOnly() throws Exception {
        String body = "{\"shopName\":\"ร้าน\",\"contactName\":\"ชื่อ\",\"phone\":\"0800000000\"}";
        mockMvc.perform(put("/vendor/profile").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/me")).andExpect(status().isUnauthorized());
        for (String bearer : new String[]{"Bearer " + tokenOf(UserAccount.Role.ORGANIZER),
                "Bearer " + tokenOf(UserAccount.Role.ADMIN),
                "Bearer " + tokenOf(UserAccount.Role.VENDOR, UserAccount.Status.SUSPENDED)}) {
            mockMvc.perform(put("/vendor/profile").contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        String vendor = "Bearer " + tokenOf(UserAccount.Role.VENDOR);
        mockMvc.perform(put("/vendor/profile").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", vendor)).andExpect(status().isOk());
        mockMvc.perform(put("/vendor/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"shopName\":\" \",\"contactName\":\"ชื่อ\",\"phone\":\"08\"}")
                .header("Authorization", vendor)).andExpect(status().isBadRequest());
    }

    @Test
    void slipSubmissionIsForVendorOnly() throws Exception {
        String path = "/invoices/" + UUID.randomUUID() + "/payments";
        var file = new MockMultipartFile("file", "slip.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart(path).file(file).param("amount", "1500")).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart(path).file(file).param("amount", "1500")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isForbidden());
        mockMvc.perform(multipart(path).file(file).param("amount", "1500")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ADMIN))).andExpect(status().isForbidden());
        mockMvc.perform(multipart(path).file(file).param("amount", "1500")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isOk());
    }

    @Test
    void slipVerificationIsForOrganizerOnly() throws Exception {
        String path = "/payments/" + UUID.randomUUID() + "/verify";
        String body = "{\"decision\":\"CONFIRM\"}";

        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ADMIN))).andExpect(status().isNotFound());
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isOk());
    }

    @Test
    void slipFileNeedsLoginAndOwnershipIsCheckedByService() throws Exception {
        String path = "/payments/" + UUID.randomUUID() + "/slip";
        when(paymentSlipService.open(any(), any()))
                .thenReturn(new PaymentSlipService.Slip(new byte[]{1}, "image/png", "png"));

        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        mockMvc.perform(get(path).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isOk());
        // HEAD ต้องไม่หลุดไปถึง handler ของ GET โดยไม่ผ่านการตรวจสิทธิ์
        mockMvc.perform(head(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void organizerPaymentListIsForOrganizerOnly() throws Exception {
        mockMvc.perform(get("/organizer/payments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/organizer/payments")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        mockMvc.perform(get("/organizer/payments")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isOk());
    }

    @Test
    void organizerProfileIsForOrganizerOnly() throws Exception {
        mockMvc.perform(get("/organizer/profile")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/organizer/profile")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        mockMvc.perform(get("/organizer/profile")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER))).andExpect(status().isOk());
    }

    @Test
    void choosingABoothIsForActiveVendorOnly() throws Exception {
        String body = "{\"boothId\":\"" + UUID.randomUUID() + "\"}";
        String submit = "{\"productCategory\":\"อาหาร\"}";
        for (var request : List.of(
                java.util.Map.entry("/events/" + eventId + "/bookings", body),
                java.util.Map.entry("/bookings/" + UUID.randomUUID() + "/submit", submit))) {
            mockMvc.perform(post(request.getKey()).contentType(MediaType.APPLICATION_JSON).content(request.getValue()))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(post(request.getKey()).contentType(MediaType.APPLICATION_JSON).content(request.getValue())
                            .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(request.getKey()).contentType(MediaType.APPLICATION_JSON).content(request.getValue())
                            .header("Authorization", "Bearer "
                                    + tokenOf(UserAccount.Role.VENDOR, UserAccount.Status.SUSPENDED)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(request.getKey()).contentType(MediaType.APPLICATION_JSON).content(request.getValue())
                            .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                    .andExpect(status().isOk());
        }
        String hold = "/bookings/" + UUID.randomUUID() + "/hold";
        mockMvc.perform(request(HttpMethod.DELETE, hold)).andExpect(status().isUnauthorized());
        mockMvc.perform(request(HttpMethod.DELETE, hold)
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(request(HttpMethod.DELETE, hold)
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        String current = "/events/" + eventId + "/bookings/hold";
        mockMvc.perform(get(current)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(current).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(current).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/events/" + eventId + "/floor-plan")).andExpect(status().isOk());
        verify(floorPlanService).view(eventId, false);
        mockMvc.perform(get("/events/" + eventId + "/floor-plan")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        verify(floorPlanService).view(eventId, true);
    }

    @Test
    void zoneRequestBodyReachesTheModeBBooking() throws Exception {
        UUID zoneId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String body = "{\"zoneId\":\"" + zoneId + "\",\"preferences\":[\"" + first + "\",\"" + second
                + "\"],\"productCategory\":\"อาหาร\"}";

        mockMvc.perform(post("/events/" + eventId + "/bookings").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());

        verify(boothBookingService).requestZone(any(), org.mockito.ArgumentMatchers.eq(eventId),
                org.mockito.ArgumentMatchers.eq(new com.event.backend.modules.booking.dto.BookingRequest(
                        null, zoneId, List.of(first, second), "อาหาร", null)));
    }

    @Test
    void cancellingAndPreviewingABookingIsForVendorsOnly() throws Exception {
        String base = "/bookings/" + UUID.randomUUID();
        String body = "{\"reason\":\"ติดธุระ\"}";
        mockMvc.perform(post(base + "/cancel").contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(base + "/cancel").contentType("application/json").content(body)
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(base + "/cancel").contentType("application/json").content(body)
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        mockMvc.perform(get(base + "/cancellation")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(base + "/cancellation")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(base + "/cancellation")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
    }

    @Test
    void vendorOnlyEndpointsOfPaymentAndCheckin() throws Exception {
        String token = "/bookings/" + UUID.randomUUID() + "/checkin-token";
        mockMvc.perform(post(token)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(token).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/vendor/payments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/vendor/payments")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/vendor/payments")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
    }

    @Test
    void invoicesNeedLoginAndTheListIsForVendors() throws Exception {
        String one = "/invoices/" + UUID.randomUUID();
        mockMvc.perform(get(one)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(one).header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/vendor/invoices")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/vendor/invoices")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/vendor/invoices")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR)))
                .andExpect(status().isOk());
    }

    @Test
    void closingAndCompletingAnEventIsForOrganizersOnly() throws Exception {
        for (String action : new String[]{"close", "complete"}) {
            mockMvc.perform(post("/events/{id}/" + action, eventId)).andExpect(status().isUnauthorized());
            for (UserAccount.Role role : new UserAccount.Role[]{UserAccount.Role.VENDOR, UserAccount.Role.ADMIN}) {
                mockMvc.perform(post("/events/{id}/" + action, eventId)
                                .header("Authorization", "Bearer " + tokenOf(role)))
                        .andExpect(status().isForbidden());
            }
            mockMvc.perform(post("/events/{id}/" + action, eventId)
                            .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void revenueReportIsForOrganizersAndAdminsOnly() throws Exception {
        org.mockito.Mockito.when(revenueReportService.build(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(new com.event.backend.modules.report.dto.RevenueReport(
                "ผู้จัดงาน", "รายเดือน 2026-12", java.time.LocalDateTime.of(2026, 12, 16, 12, 0), java.util.List.of(),
                java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO));

        mockMvc.perform(get("/reports/revenue").param("fmt", "xlsx")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/reports/revenue").param("fmt", "xlsx")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        // HEAD ต้องไม่หลุดด่านสิทธิ์ไปถึง handler ของ GET
        mockMvc.perform(request(org.springframework.http.HttpMethod.HEAD, "/reports/revenue").param("fmt", "xlsx")
                .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.VENDOR))).andExpect(status().isForbidden());
        mockMvc.perform(request(org.springframework.http.HttpMethod.HEAD, "/reports/revenue").param("fmt", "xlsx"))
                .andExpect(status().isUnauthorized());
        for (UserAccount.Role role : new UserAccount.Role[]{UserAccount.Role.ORGANIZER, UserAccount.Role.ADMIN}) {
            for (String fmt : new String[]{"xlsx", "pdf"}) {
                mockMvc.perform(get("/reports/revenue").param("fmt", fmt)
                        .header("Authorization", "Bearer " + tokenOf(role))).andExpect(status().isOk());
            }
        }
    }

    @Test
    void notificationsNeedLoginButAnyRoleMayUseItsOwn() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(get("/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/notifications/{id}/read", id)).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/notifications/read-all")).andExpect(status().isUnauthorized());
        for (UserAccount.Role role : UserAccount.Role.values()) {
            String bearer = "Bearer " + tokenOf(role);
            mockMvc.perform(get("/notifications").header("Authorization", bearer)).andExpect(status().isOk());
            mockMvc.perform(patch("/notifications/{id}/read", id).header("Authorization", bearer))
                    .andExpect(status().isOk());
            mockMvc.perform(patch("/notifications/read-all").header("Authorization", bearer))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void dashboardNeedsLoginButAnyRoleMayRead() throws Exception {
        mockMvc.perform(get("/dashboard")).andExpect(status().isUnauthorized());
        for (UserAccount.Role role : UserAccount.Role.values()) {
            mockMvc.perform(get("/dashboard").header("Authorization", "Bearer " + tokenOf(role)))
                    .andExpect(status().isOk());
        }
        // ถูกระงับหรือแบนแล้วไม่มี role จึงเข้าแดชบอร์ดของ Admin ไม่ได้ แม้ token ยังไม่หมดอายุ
        for (UserAccount.Status blocked : new UserAccount.Status[]{UserAccount.Status.SUSPENDED,
                UserAccount.Status.BANNED}) {
            mockMvc.perform(get("/dashboard").header("Authorization",
                    "Bearer " + tokenOf(UserAccount.Role.ADMIN, blocked))).andExpect(status().isForbidden());
        }
    }

    @Test
    void onlyReadingEventsIsPublic() throws Exception {
        mockMvc.perform(get("/events")).andExpect(status().isOk());
        mockMvc.perform(get("/public/events").param("q", "ตลาด").param("date", "2026-12-20").param("page", "0"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/public/events")).andExpect(status().isMethodNotAllowed());
        mockMvc.perform(get("/public/events/" + eventId)).andExpect(status().isOk());
        mockMvc.perform(get("/public/events/" + eventId + "/layout")).andExpect(status().isOk());
        mockMvc.perform(get("/public/events/" + eventId + "/vendors").param("q", "กาแฟ"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/events/" + eventId)).andExpect(status().isOk());
        mockMvc.perform(post("/events")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/events/" + eventId)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/events/" + eventId + "/booths")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/events/" + eventId + "/zones")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/events/" + eventId + "/bookings")).andExpect(status().isUnauthorized());
    }

    @Test
    void auditLogIsForAdminOnly() throws Exception {
        mockMvc.perform(get("/admin/audit-logs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/audit-logs")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ORGANIZER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/audit-logs")
                        .header("Authorization", "Bearer " + tokenOf(UserAccount.Role.ADMIN)))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions accountAction(String path, String token)
            throws Exception {
        var request = post(path, UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"TEMPORARY\",\"reason\":\"test\"}");
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private org.springframework.test.web.servlet.ResultActions approve(String token) throws Exception {
        var request = patch("/events/{id}/approval", eventId).contentType(MediaType.APPLICATION_JSON)
                .content(APPROVE_BODY);
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private org.springframework.test.web.servlet.ResultActions submit(String token) throws Exception {
        var request = post("/events/{id}/submit", eventId);
        return mockMvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    /** ออก token จริงให้บัญชีที่ role ตามที่ระบุ และให้ repository ที่ mock ไว้คืนบัญชีนั้นตอน filter ตรวจ */
    private String tokenOf(UserAccount.Role role) {
        return tokenOf(role, UserAccount.Status.ACTIVE);
    }

    private String tokenOf(UserAccount.Role role, UserAccount.Status accountStatus) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setEmail(role.name().toLowerCase() + "@example.com");
        account.setDisplayName(role.name());
        account.setRole(role);
        account.setStatus(accountStatus);
        if (role == UserAccount.Role.ORGANIZER) {
            account.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        }
        when(userAccountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        return jwtService.issue(account);
    }
}
