package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.OrganizerChecklist;
import com.event.backend.modules.admin.dto.OrganizerRequestDetail;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.dto.OrganizerRequestSummary;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminOrganizerRequestServiceTest {

    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final AdminOrganizerRequestService service =
            new AdminOrganizerRequestService(organizerRequestRepository, userAccountRepository, auditLogService);

    @Test
    void listQueriesStatusWithNearestDueFirst() {
        when(organizerRequestRepository.findByStatus(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 10), 0));

        service.list("Approved", 1, 10);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(organizerRequestRepository).findByStatus(eq(OrganizerRequest.Status.APPROVED), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort()).containsExactly(Sort.Order.asc("reviewDueAt"), Sort.Order.asc("code"));
    }

    @Test
    void listMapsOverduePendingRequest() {
        OrganizerRequest request = request(OrganizerRequest.Status.PENDING, LocalDateTime.of(2000, 1, 5, 10, 0));
        when(organizerRequestRepository.findByStatus(any(), any()))
                .thenReturn(new PageImpl<>(List.of(request), PageRequest.of(0, 20), 1));

        OrganizerRequestPage result = service.list("pending", 0, 20);

        OrganizerRequestSummary item = result.itemList().getFirst();
        assertThat(item.code()).isEqualTo("ORG-0012");
        assertThat(item.applicantName()).isEqualTo("ตลาดตัวอย่าง");
        assertThat(item.submittedAt()).isEqualTo(LocalDateTime.of(2000, 1, 1, 10, 0));
        assertThat(item.reviewDueAt()).isEqualTo(LocalDateTime.of(2000, 1, 5, 10, 0));
        assertThat(item.overdue()).isTrue();
        assertThat(item.remainingBusinessDay()).isNegative();
        assertThat(result.totalElement()).isEqualTo(1);
        assertThat(result.totalPage()).isEqualTo(1);
    }

    @Test
    void listMapsPendingRequestBeforeDue() {
        OrganizerRequest request = request(OrganizerRequest.Status.PENDING, LocalDateTime.of(2100, 1, 5, 10, 0));
        when(organizerRequestRepository.findByStatus(any(), any()))
                .thenReturn(new PageImpl<>(List.of(request), PageRequest.of(0, 20), 1));

        OrganizerRequestSummary item = service.list("pending", 0, 20).itemList().getFirst();

        assertThat(item.overdue()).isFalse();
        assertThat(item.remainingBusinessDay()).isPositive();
    }

    @Test
    void listRejectsPageWhoseOffsetExceedsInt() {
        assertRejected("pending", Integer.MAX_VALUE, 100, "page มีค่ามากเกินไป");
    }

    @Test
    void listHidesSlaOfReviewedRequest() {
        OrganizerRequest request = request(OrganizerRequest.Status.REJECTED, LocalDateTime.of(2000, 1, 5, 10, 0));
        when(organizerRequestRepository.findByStatus(any(), any()))
                .thenReturn(new PageImpl<>(List.of(request), PageRequest.of(0, 20), 1));

        OrganizerRequestSummary item = service.list("rejected", 0, 20).itemList().getFirst();

        assertThat(item.remainingBusinessDay()).isNull();
        assertThat(item.overdue()).isFalse();
    }

    @Test
    void listRejectsUnknownStatus() {
        assertRejected("done", 0, 20, "status ต้องเป็น pending, approved หรือ rejected");
    }

    @Test
    void listRejectsPageOutOfRange() {
        String message = "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100";

        assertRejected("pending", -1, 20, message);
        assertRejected("pending", 0, 0, message);
        assertRejected("pending", 0, 101, message);
    }

    @Test
    void remainingBusinessDaySkipsWeekend() {
        // 2026-12-03 เป็นวันพฤหัสบดี
        LocalDate thursday = LocalDate.of(2026, 12, 3);

        assertThat(AdminOrganizerRequestService.remainingBusinessDay(thursday, LocalDate.of(2026, 12, 8))).isEqualTo(3);
        assertThat(AdminOrganizerRequestService.remainingBusinessDay(thursday, thursday)).isZero();
        assertThat(AdminOrganizerRequestService.remainingBusinessDay(LocalDate.of(2026, 12, 8), thursday)).isEqualTo(-3);
    }

    @Test
    void detailMapsContactDocumentOrderAndChecklist() {
        OrganizerRequest request = fullRequest(OrganizerRequest.Status.PENDING);
        request.setDataComplete(true);
        request.setNameMatched(true);
        request.getDocumentList().add(document(OrganizerDocument.Type.PORTFOLIO, LocalDateTime.of(2026, 12, 1, 9, 0)));
        request.getDocumentList().add(document(OrganizerDocument.Type.ID_CARD, LocalDateTime.of(2026, 12, 1, 10, 0)));
        when(organizerRequestRepository.findById(request.getId())).thenReturn(Optional.of(request));

        OrganizerRequestDetail detail = service.detail(request.getId());

        assertThat(detail.code()).isEqualTo("ORG-0012");
        assertThat(detail.contactName()).isEqualTo("คุณตัวอย่าง ทดสอบ");
        assertThat(detail.contactEmail()).isEqualTo("contact@example.com");
        assertThat(detail.businessType()).isEqualTo("นิติบุคคล");
        assertThat(detail.businessDetail()).isEqualTo("จัดตลาดนัด 4 ครั้ง");
        assertThat(detail.documentList()).extracting(item -> item.type())
                .containsExactly(OrganizerDocument.Type.ID_CARD, OrganizerDocument.Type.PORTFOLIO);
        assertThat(detail.checklist()).isEqualTo(new OrganizerChecklist(true, false, true, false));
        assertThat(detail.checkedCount()).isEqualTo(2);
        assertThat(detail.checkedTotal()).isEqualTo(4);
        assertThat(detail.overdue()).isTrue();
    }

    @Test
    void detailRejectsUnknownRequest() {
        UUID id = UUID.randomUUID();
        when(organizerRequestRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(id))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND))
                .hasMessage("ไม่พบคำขอ");
    }

    @Test
    void updateChecklistSavesAllFourFieldsAndAudits() {
        OrganizerRequest request = fullRequest(OrganizerRequest.Status.PENDING);
        UserAccount admin = new UserAccount();
        UUID adminId = UUID.randomUUID();
        when(organizerRequestRepository.findById(request.getId())).thenReturn(Optional.of(request));
        when(userAccountRepository.findById(adminId)).thenReturn(Optional.of(admin));

        OrganizerRequestDetail detail = service.updateChecklist(adminId, request.getId(),
                new OrganizerChecklist(true, true, true, false));

        verify(organizerRequestRepository).save(request);
        assertThat(request.isDataComplete()).isTrue();
        assertThat(request.isDocumentValid()).isTrue();
        assertThat(request.isNameMatched()).isTrue();
        assertThat(request.isHistoryTrusted()).isFalse();
        assertThat(detail.checkedCount()).isEqualTo(3);
        verify(auditLogService).recordOrganizerAction(admin, request.getId(), "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_CHECKLIST_UPDATE,
                "dataComplete=true documentValid=true nameMatched=true historyTrusted=false");
    }

    @Test
    void updateChecklistRejectsReviewedRequest() {
        OrganizerRequest request = fullRequest(OrganizerRequest.Status.APPROVED);
        when(organizerRequestRepository.findById(request.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.updateChecklist(UUID.randomUUID(), request.getId(),
                new OrganizerChecklist(true, true, true, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessage("คำขอพิจารณาแล้ว แก้ผลการตรวจไม่ได้");
        verify(organizerRequestRepository, never()).save(any());
        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateChecklistRejectsUnknownRequest() {
        UUID id = UUID.randomUUID();
        when(organizerRequestRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateChecklist(UUID.randomUUID(), id,
                new OrganizerChecklist(true, true, true, true)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND))
                .hasMessage("ไม่พบคำขอ");
        verifyNoInteractions(auditLogService);
    }

    private static OrganizerRequest fullRequest(OrganizerRequest.Status status) {
        OrganizerRequest request = request(status, LocalDateTime.of(2000, 1, 5, 10, 0));
        request.setId(UUID.randomUUID());
        request.setContactName("คุณตัวอย่าง ทดสอบ");
        request.setContactEmail("contact@example.com");
        request.setContactPhone("0800000000");
        request.setBusinessType("นิติบุคคล");
        request.setBusinessAddress("กรุงเทพฯ");
        request.setBusinessDetail("จัดตลาดนัด 4 ครั้ง");
        return request;
    }

    private static OrganizerDocument document(OrganizerDocument.Type type, LocalDateTime uploadedAt) {
        OrganizerDocument document = new OrganizerDocument();
        document.setId(UUID.randomUUID());
        document.setType(type);
        document.setUploadedAt(uploadedAt);
        return document;
    }

    private void assertRejected(String status, int page, int size, String message) {
        assertThatThrownBy(() -> service.list(status, page, size))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessage(message);
        verifyNoInteractions(organizerRequestRepository);
    }

    private static OrganizerRequest request(OrganizerRequest.Status status, LocalDateTime reviewDueAt) {
        OrganizerRequest request = new OrganizerRequest();
        request.setCode("ORG-0012");
        request.setBusinessName("ตลาดตัวอย่าง");
        request.setStatus(status);
        request.setSubmittedAt(LocalDateTime.of(2000, 1, 1, 10, 0));
        request.setReviewDueAt(reviewDueAt);
        return request;
    }
}
