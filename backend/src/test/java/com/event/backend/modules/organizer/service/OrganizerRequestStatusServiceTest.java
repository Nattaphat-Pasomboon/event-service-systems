package com.event.backend.modules.organizer.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.MyOrganizerRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrganizerRequestStatusServiceTest {

    private final OrganizerRequestRepository repository = mock(OrganizerRequestRepository.class);
    private final OrganizerRequestStatusService service = new OrganizerRequestStatusService(repository, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID userId = UUID.randomUUID();

    @Test
    void pendingRequestIsUnderReviewWithRemainingDay() {
        given(OrganizerRequest.Status.PENDING, now().plusDays(10));

        MyOrganizerRequest result = service.latestOf(userId);

        assertThat(result.currentStep()).isEqualTo(MyOrganizerRequest.Step.REVIEW);
        assertThat(result.remainingBusinessDay()).isPositive();
        assertThat(result.overdue()).isFalse();
        assertThat(result.rejectTopic()).isNull();
    }

    @Test
    void pendingRequestPastDueIsOverdue() {
        given(OrganizerRequest.Status.PENDING, now().minusDays(1));

        assertThat(service.latestOf(userId).overdue()).isTrue();
    }

    @Test
    void rejectedRequestShowsReasonAndReusableFile() {
        OrganizerRequest request = given(OrganizerRequest.Status.REJECTED, now().minusDays(1));
        request.getDocumentList().add(document(OrganizerDocument.Type.BUSINESS_PHOTO, "photo"));
        request.getDocumentList().add(document(OrganizerDocument.Type.ID_CARD, "card"));

        MyOrganizerRequest result = service.latestOf(userId);

        assertThat(result.currentStep()).isEqualTo(MyOrganizerRequest.Step.RESULT);
        assertThat(result.rejectTopic()).isEqualTo("เอกสารไม่ครบ");
        assertThat(result.rejectDetail()).isEqualTo("ขาดสำเนาบัตร");
        assertThat(result.remainingBusinessDay()).isNull();
        assertThat(result.overdue()).isFalse();
        assertThat(result.documentList()).extracting(MyOrganizerRequest.Document::fileKey)
                .containsExactly("card", "photo");
    }

    @Test
    void returnsSubmittedDataForResubmission() {
        OrganizerRequest request = given(OrganizerRequest.Status.REJECTED, now());
        request.setCode("ORG-0007");
        request.setContactName("สมชาย");
        request.setContactEmail("somchai@example.com");
        request.setContactPhone("081-234-5678");
        request.setBusinessName("ตลาดนัด");
        request.setBusinessType("อีเวนต์");
        request.setBusinessAddress("กรุงเทพ");
        request.setBusinessDetail("จัดตลาดทุกเดือน");
        request.setSubmittedAt(LocalDateTime.of(2026, 12, 1, 9, 0));
        request.setReviewDueAt(LocalDateTime.of(2026, 12, 4, 9, 0));
        request.setReviewedAt(LocalDateTime.of(2026, 12, 3, 14, 0));

        MyOrganizerRequest result = service.latestOf(userId);

        assertThat(result.code()).isEqualTo("ORG-0007");
        assertThat(result.contactName()).isEqualTo("สมชาย");
        assertThat(result.contactEmail()).isEqualTo("somchai@example.com");
        assertThat(result.contactPhone()).isEqualTo("081-234-5678");
        assertThat(result.businessName()).isEqualTo("ตลาดนัด");
        assertThat(result.businessType()).isEqualTo("อีเวนต์");
        assertThat(result.businessAddress()).isEqualTo("กรุงเทพ");
        assertThat(result.businessDetail()).isEqualTo("จัดตลาดทุกเดือน");
        assertThat(result.submittedAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
        assertThat(result.reviewDueAt()).isEqualTo(LocalDateTime.of(2026, 12, 4, 9, 0));
        assertThat(result.reviewedAt()).isEqualTo(LocalDateTime.of(2026, 12, 3, 14, 0));
    }

    @Test
    void approvedRequestHidesLeftoverRejectReason() {
        given(OrganizerRequest.Status.APPROVED, now());

        MyOrganizerRequest result = service.latestOf(userId);

        assertThat(result.currentStep()).isEqualTo(MyOrganizerRequest.Step.RESULT);
        assertThat(result.rejectTopic()).isNull();
        assertThat(result.rejectDetail()).isNull();
    }

    @Test
    void userWithoutRequestGetsNotFound() {
        assertThatThrownBy(() -> service.latestOf(userId))
                .hasMessage("ยังไม่มีคำขอเป็นผู้จัดงาน")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private OrganizerRequest given(OrganizerRequest.Status status, LocalDateTime dueAt) {
        OrganizerRequest request = new OrganizerRequest();
        request.setStatus(status);
        request.setReviewDueAt(dueAt);
        request.setRejectTopic("เอกสารไม่ครบ");
        request.setRejectDetail("ขาดสำเนาบัตร");
        when(repository.findFirstByUser_IdOrderBySubmittedAtDescCodeDesc(userId)).thenReturn(Optional.of(request));
        return request;
    }

    private static OrganizerDocument document(OrganizerDocument.Type type, String key) {
        OrganizerDocument document = new OrganizerDocument();
        document.setType(type);
        document.setFileKey(key);
        document.setUploadedAt(now());
        return document;
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(BackendApplication.TIME_ZONE);
    }
}
