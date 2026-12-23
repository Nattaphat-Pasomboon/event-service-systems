package com.event.backend.modules.organizer.service;

import java.time.Clock;
import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreate;
import com.event.backend.modules.organizer.dto.OrganizerRequestCreated;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizerRequestSubmissionService {

    private static final int REVIEW_BUSINESS_DAY = 3;

    private final OrganizerRequestRepository organizerRequestRepository;
    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore encryptedFileStore;

    private final TransactionOperations transaction;
    private final Clock clock;

    public OrganizerRequestCreated submit(UUID userId, OrganizerRequestCreate form) {
        // ตรวจบัญชีก่อนไฟล์ บัญชีที่ยื่นไม่ได้จะได้ไม่ถูกบอกให้อัปโหลดใหม่ แล้วตรวจซ้ำใน transaction หลังล็อก
        OrganizerApplicant.require(userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้")));
        // ตรวจไฟล์กับ MinIO ก่อนเปิด transaction ถ้า MinIO ช้าจะไม่ถือ connection และล็อกบัญชีค้างไว้
        List<OrganizerDocument> documentList = documentOf(userId, form);
        return transaction.execute(status -> save(userId, form, documentList));
    }

    private OrganizerRequestCreated save(UUID userId, OrganizerRequestCreate form,
                                         List<OrganizerDocument> documentList) {
        // ล็อกบัญชีก่อนอ่านอย่างอื่น กันกดส่งซ้ำพร้อมกันแล้วได้คำขอรอตรวจสองใบ
        UserAccount applicant = userAccountRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        OrganizerApplicant.require(applicant);
        if (organizerRequestRepository.existsByUser_IdAndStatus(userId, OrganizerRequest.Status.PENDING)) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีคำขอที่รอตรวจอยู่แล้ว");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        OrganizerRequest request = new OrganizerRequest();
        request.setUser(applicant);
        request.setContactName(form.contactName().trim());
        request.setContactEmail(form.contactEmail().trim());
        request.setContactPhone(form.contactPhone().trim());
        request.setBusinessName(form.businessName().trim());
        request.setBusinessType(form.businessType().trim());
        request.setBusinessAddress(form.businessAddress().trim());
        request.setBusinessDetail(form.businessDetail() == null || form.businessDetail().isBlank()
                ? null : form.businessDetail().trim());
        request.setSubmittedAt(now);
        request.setReviewDueAt(BusinessDay.add(now, REVIEW_BUSINESS_DAY));
        documentList.forEach(document -> {
            document.setOrganizerRequest(request);
            request.getDocumentList().add(document);
        });
        request.setCode("ORG-%04d".formatted(organizerRequestRepository.findLastCodeNumber() + 1));
        // สมัครใหม่หลังถูกปฏิเสธ บัญชีต้องกลับไปรอตรวจ
        applicant.setOrganizerStatus(UserAccount.OrganizerStatus.PENDING);

        try {
            organizerRequestRepository.saveAndFlush(request);
        } catch (DataIntegrityViolationException failure) {
            // สองบัญชียื่นพร้อมกันจะได้เลขเดียวกัน unique key กันไว้ ให้ส่งใหม่
            throw new BusinessException(HttpStatus.CONFLICT, "มีคำขอเข้ามาพร้อมกัน กรุณาส่งอีกครั้ง");
        }
        return new OrganizerRequestCreated(request.getId(), request.getCode(), request.getStatus(),
                request.getSubmittedAt(), request.getReviewDueAt());
    }

    private List<OrganizerDocument> documentOf(UUID userId, OrganizerRequestCreate form) {
        Map<String, OrganizerDocument.Type> typeByKey = new LinkedHashMap<>();
        collect(typeByKey, form.idCardKey(), OrganizerDocument.Type.ID_CARD);
        String registrationKey = form.businessRegistrationKey();
        if (registrationKey != null && !registrationKey.isBlank()) {
            collect(typeByKey, registrationKey, OrganizerDocument.Type.BUSINESS_REGISTRATION);
        }
        List<String> photoKeyList = form.businessPhotoKeyList() == null ? List.of() : form.businessPhotoKeyList();
        photoKeyList.forEach(key -> collect(typeByKey, key, OrganizerDocument.Type.BUSINESS_PHOTO));
        Set<String> attached = new HashSet<>(organizerRequestRepository.findDocumentKeyByUserId(userId));
        return typeByKey.entrySet().stream()
                .map(entry -> uploaded(userId, entry.getKey(), entry.getValue(), attached))
                .toList();
    }

    private static void collect(Map<String, OrganizerDocument.Type> typeByKey, String key,
                                OrganizerDocument.Type type) {
        if (typeByKey.putIfAbsent(key, type) != null) {
            throw new BusinessException("แนบไฟล์เดียวกันซ้ำไม่ได้");
        }
    }

    private OrganizerDocument uploaded(UUID userId, String key, OrganizerDocument.Type type,
                                       Set<String> attached) {
        Instant uploadedAt = Optional.of(key)
                .filter(candidate -> FileKeySpace.ORGANIZER_DOCUMENT.isOwnedBy(candidate, userId))
                .flatMap(encryptedFileStore::uploadedAt)
                .orElseThrow(() -> new BusinessException("ไม่พบไฟล์แนบ กรุณาอัปโหลดใหม่"));
        // ไฟล์ของคำขอเก่าไม่ถูกลบ ใช้ยื่นใหม่ได้ไม่ว่าจะอัปโหลดมานานแค่ไหน
        if (!attached.contains(key)
                && uploadedAt.isBefore(Instant.now(clock).minus(UploadPolicy.ATTACHABLE_AGE))) {
            throw new BusinessException("ไฟล์แนบหมดอายุ กรุณาอัปโหลดใหม่");
        }
        OrganizerDocument document = new OrganizerDocument();
        document.setType(type);
        document.setFileKey(key);
        document.setUploadedAt(LocalDateTime.ofInstant(uploadedAt, BackendApplication.TIME_ZONE));
        return document;
    }
}
