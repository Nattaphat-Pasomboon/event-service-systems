package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.TransactionPage;
import com.event.backend.modules.admin.dto.TransactionSummary;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;

/** Admin เห็นเฉพาะธุรกรรมที่เปิดเป็นเคสใน transaction_case ไม่เห็นการชำระเงินทั่วไป */
@Service
@RequiredArgsConstructor
public class AdminTransactionService {

    private static final int MAX_SIZE = 100;
    // ช่วงปีที่รับ กันค่าที่เกินช่วง DATETIME ของ MySQL
    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2999, 12, 31);
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "code");
    private static final Sort MOST_OVERDUE_FIRST = Sort.by("refundDueAt", "code");

    private final TransactionCaseRepository transactionCaseRepository;

    /** from และ to คือวันที่เปิดเคส นับรวมทั้งสองวัน ไม่ระบุ = ไม่จำกัด */
    @Transactional(readOnly = true)
    public TransactionPage list(String status, LocalDate from, LocalDate to, int page, int size) {
        TransactionCase.Status wanted = parseStatus(status);
        DateRange range = dateRange(from, to);
        return toPage(transactionCaseRepository.search(wanted, range.from(), range.until(),
                pageable(page, size, NEWEST_FIRST)), page, size);
    }

    /** เคสคืนเงินที่เลยกำหนดและยังไม่ปิด (OPEN, MONITORING, ESCALATED) */
    @Transactional(readOnly = true)
    public TransactionPage overdueRefund(boolean overdue, int page, int size) {
        if (!overdue) {
            throw new BusinessException("ดูได้เฉพาะการคืนเงินที่เลยกำหนด (overdue=true)");
        }
        return toPage(transactionCaseRepository.searchOverdue(
                TransactionCase.Type.REFUND_OVERDUE, TransactionCase.Status.RESOLVED,
                LocalDateTime.now(BackendApplication.TIME_ZONE),
                pageable(page, size, MOST_OVERDUE_FIRST)), page, size);
    }

    /** ครอบทั้งวันของ from และ to (until ไม่นับรวม) */
    record DateRange(LocalDateTime from, LocalDateTime until) {
    }

    static DateRange dateRange(LocalDate from, LocalDate to) {
        LocalDate first = from == null ? EARLIEST : from;
        LocalDate last = to == null ? LATEST : to;
        if (isOutOfRange(first) || isOutOfRange(last)) {
            throw new BusinessException("from และ to ต้องอยู่ระหว่างปี 1900 ถึง 2999");
        }
        if (first.isAfter(last)) {
            throw new BusinessException("from ต้องไม่อยู่หลัง to");
        }
        return new DateRange(first.atStartOfDay(), last.plusDays(1).atStartOfDay());
    }

    private static boolean isOutOfRange(LocalDate date) {
        return date.isBefore(EARLIEST) || date.isAfter(LATEST);
    }

    private static TransactionCase.Status parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return Arrays.stream(TransactionCase.Status.values())
                .filter(value -> value.name().equalsIgnoreCase(status))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        "status ต้องเป็น open, resolved, monitoring หรือ escalated"));
    }

    static Pageable pageable(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        return PageRequest.of(page, size, sort);
    }

    private static TransactionPage toPage(Page<TransactionCase> found, int page, int size) {
        return new TransactionPage(found.getContent().stream().map(TransactionSummary::from).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }
}
