package com.event.backend.modules.refund.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.refund.dto.RefundHistoryView;
import com.event.backend.modules.refund.dto.RefundPage;
import com.event.backend.modules.refund.dto.RefundView;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** รายการคืนเงิน ประวัติ รายงาน และการบันทึกว่าคืนแล้วพร้อมสลิป เงินโอนกันนอกระบบ */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    /** คีย์ของสลิปคืนเงิน เก็บเข้ารหัสเพราะมีข้อมูลบัญชีธนาคาร */
    private static final String SLIP_KEY_ROOT = "refund-slip/booking/";
    private static final int MAX_SLIP_MEGABYTE = 5;
    private static final int MAX_NOTE_LENGTH = 500;
    private static final int MAX_PAGE_SIZE = 100;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final RefundRepository refundRepository;
    private final RefundHistoryRepository historyRepository;
    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore fileStore;
    private final ApplicationEventPublisher eventPublisher;
    private final RefundCaseService caseService;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    /** ขอบเขตที่ผู้ใช้เห็น null คือไม่จำกัด (Admin) note เป็นบันทึกของผู้จัดงาน ไม่ส่งให้ผู้ค้า */
    private record Scope(UUID organizerId, UUID vendorId) {

        boolean withNote() {
            return vendorId == null;
        }
    }

    @Transactional(readOnly = true)
    public RefundPage list(UUID organizerId, Refund.Status status, UUID eventId, int page, int size) {
        return search(new Scope(organizerId, null), status, eventId, null, page, size);
    }

    /** รายการเงินคืนของผู้ค้าคนนี้ */
    @Transactional(readOnly = true)
    public RefundPage listForVendor(UUID vendorId, Refund.Status status, int page, int size) {
        return search(new Scope(null, vendorId), status, null, null, page, size);
    }

    /** ผู้จัดงานเห็นของงานตัวเอง ผู้ค้าเห็นของตัวเอง Admin เห็นทั้งหมด */
    @Transactional(readOnly = true)
    public RefundPage find(UUID userId, Refund.Status status, UUID eventId, UUID caseId, int page, int size) {
        return search(scope(userId), status, eventId, caseId, page, size);
    }

    /** รายงาน CSV ตามตัวกรองเดียวกับ find ครบทุกแถว มี BOM ให้ Excel อ่านภาษาไทยถูก */
    @Transactional(readOnly = true)
    public byte[] export(UUID userId, Refund.Status status, UUID eventId, UUID caseId) {
        Scope scope = scope(userId);
        LocalDateTime now = LocalDateTime.now(clock);
        Stream<String> header = Stream.of(row("งาน", "ผู้ค้า", "โซน", "บูธ", "ยอดคืน", "ยอดจากสลิปที่ยังไม่ตรวจ",
                "สถานะ", "กำหนดคืน", "เลยกำหนด", "คืนเมื่อ", "ร้องเรียนเมื่อ", "คำร้องเรียน", "หมายเหตุ"));
        Stream<String> body = refundRepository.search(scope.organizerId(), scope.vendorId(), status, eventId, caseId,
                        Pageable.unpaged()).stream()
                .map(refund -> view(refund, now, scope.withNote()))
                .map(item -> row(item.eventName(), item.vendorName(), item.zoneName(), item.boothCode(),
                        item.amount().toPlainString(), item.unverifiedAmount().toPlainString(),
                        item.status() == Refund.Status.REFUNDED ? "คืนแล้ว" : "รอคืน", dateTime(item.dueAt()),
                        item.overdue() ? "ใช่" : "ไม่", dateTime(item.refundedAt()),
                        dateTime(item.complainedAt()), item.complaint(), item.note()));
        String csv = Stream.concat(header, body).collect(Collectors.joining("\r\n", "﻿", "\r\n"));
        return csv.getBytes(StandardCharsets.UTF_8);
    }

    /** รายการเดียว ผู้ค้าเห็นของตัวเอง ผู้จัดงานเห็นของงานตัวเอง Admin เห็นทั้งหมด คนอื่นตอบ 404 */
    @Transactional(readOnly = true)
    public RefundView get(UUID userId, UUID refundId) {
        Scope scope = scope(userId);
        return view(visible(scope, refundId), LocalDateTime.now(clock), scope.withNote());
    }

    private Refund visible(Scope scope, UUID refundId) {
        return refundRepository.findById(refundId)
                .filter(found -> found.getBooking() != null)
                .filter(found -> scope.organizerId() == null || (found.getBooking().getEvent().getOrganizer() != null
                        && scope.organizerId().equals(found.getBooking().getEvent().getOrganizer().getId())))
                .filter(found -> scope.vendorId() == null
                        || scope.vendorId().equals(found.getBooking().getVendor().getId()))
                .orElseThrow(RefundService::notFound);
    }

    @Transactional(readOnly = true)
    public List<RefundHistoryView> history(UUID userId, UUID refundId) {
        visible(scope(userId), refundId);
        return historyRepository.findByRefund_IdOrderByCreatedAtAscIdAsc(refundId).stream()
                .map(item -> new RefundHistoryView(item.getAction(),
                        item.getActor() == null ? null : item.getActor().getDisplayName(), item.getDetail(),
                        item.getCreatedAt()))
                .toList();
    }

    private Scope scope(UUID userId) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        return switch (account.getRole()) {
            case ADMIN -> new Scope(null, null);
            case ORGANIZER -> new Scope(userId, null);
            case VENDOR -> new Scope(null, userId);
        };
    }

    private RefundPage search(Scope scope, Refund.Status status, UUID eventId, UUID caseId, int page, int size) {
        Page<Refund> found = refundRepository.search(scope.organizerId(), scope.vendorId(), status, eventId, caseId,
                pageable(page, size));
        LocalDateTime now = LocalDateTime.now(clock);
        return new RefundPage(found.getContent().stream().map(item -> view(item, now, scope.withNote())).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_PAGE_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        return PageRequest.of(page, size);
    }

    /**
     * บันทึกว่าคืนเงินแล้ว บันทึกได้ครั้งเดียว อัปโหลดสลิปนอก transaction ตรวจสิทธิ์ก่อนอัปโหลด
     * แล้วตรวจซ้ำใต้ lock ตอนบันทึก ไม่ผ่านให้ลบไฟล์ทิ้ง
     */
    public RefundView complete(UUID organizerId, UUID refundId, MultipartFile file, String note) {
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (cleanNote != null && cleanNote.length() > MAX_NOTE_LENGTH) {
            throw new BusinessException("หมายเหตุต้องไม่เกิน " + MAX_NOTE_LENGTH + " ตัวอักษร");
        }
        byte[] content = UploadPolicy.read(file, MAX_SLIP_MEGABYTE);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        UUID bookingId = transaction.execute(status -> requireRefundable(organizerId, refundId).getBooking().getId());
        String key = "%s%s/%s.%s".formatted(SLIP_KEY_ROOT, bookingId, UUID.randomUUID(), type.extension());
        fileStore.put(key, content);
        try {
            return transaction.execute(status -> record(organizerId, refundId, cleanNote, key));
        } catch (RuntimeException failure) {
            removeQuietly(key);
            throw failure;
        }
    }

    private Refund requireRefundable(UUID organizerId, UUID refundId) {
        // ของผู้จัดงานคนอื่นตอบเหมือนไม่มี
        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .filter(found -> found.getBooking() != null && found.getBooking().getEvent().getOrganizer() != null
                        && organizerId.equals(found.getBooking().getEvent().getOrganizer().getId()))
                .orElseThrow(RefundService::notFound);
        if (refund.getStatus() == Refund.Status.REFUNDED) {
            throw new BusinessException(HttpStatus.CONFLICT, "รายการนี้บันทึกว่าคืนเงินแล้ว");
        }
        return refund;
    }

    private RefundView record(UUID organizerId, UUID refundId, String cleanNote, String key) {
        Refund refund = requireRefundable(organizerId, refundId);
        if (refund.getDisputeCase() != null) {
            caseService.lock(refund.getDisputeCase());
        }
        Booking booking = refund.getBooking();
        LocalDateTime now = LocalDateTime.now(clock);

        UserAccount organizer = userAccountRepository.getReferenceById(organizerId);
        refund.setStatus(Refund.Status.REFUNDED);
        refund.setSlipKey(key);
        refund.setNote(cleanNote);
        refund.setRefundedAt(now);
        refund.setRefundedBy(organizer);
        refundRepository.saveAndFlush(refund);
        historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.REFUNDED, organizer, null, now));
        if (refund.getDisputeCase() != null) {
            caseService.afterRefund(refund.getDisputeCase(), now);
        }
        eventPublisher.publishEvent(RefundNotice.of(RefundNotice.Type.REFUNDED, booking, refund.getAmount(),
                null, refund.getDueAt(), ""));
        return view(refund, now, true);
    }

    private void removeQuietly(String key) {
        try {
            fileStore.delete(key);
        } catch (BusinessException failure) {
            log.warn("Could not remove unattached refund slip {}", key);
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบรายการคืนเงิน");
    }

    private static String row(String... cell) {
        return Stream.of(cell).map(RefundService::cell).collect(Collectors.joining(","));
    }

    /** ครอบด้วยเครื่องหมายคำพูดทุกช่อง และกันข้อความที่ Excel จะตีความเป็นสูตร (ชื่อและคำร้องเรียนผู้ใช้พิมพ์เอง) */
    private static String cell(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? "" : value.format(DATE_TIME);
    }

    private static RefundView view(Refund refund, LocalDateTime now, boolean withNote) {
        Booking booking = refund.getBooking();
        return new RefundView(refund.getId(), booking.getId(), booking.getEvent().getId(), booking.getEvent().getName(),
                booking.getVendor().getDisplayName(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(), refund.getAmount(),
                refund.getUnverifiedAmount(), refund.getStatus(), refund.getDueAt(),
                refund.getStatus() == Refund.Status.PENDING && now.isAfter(refund.getDueAt()), refund.getRefundedAt(),
                withNote ? refund.getNote() : null, refund.getSlipKey() != null, refund.getComplaint(),
                refund.getComplainedAt());
    }
}
