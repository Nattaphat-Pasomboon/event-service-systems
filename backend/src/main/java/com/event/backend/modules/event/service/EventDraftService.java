package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.event.dto.CancellationPolicyRule;
import com.event.backend.modules.event.dto.EventCreate;
import com.event.backend.modules.event.dto.EventUpdate;
import com.event.backend.modules.event.dto.OrganizerEvent;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** ผู้จัดงานสร้างและแก้ Event ตรวจรูปกับ MinIO ก่อนเปิด transaction เพื่อไม่ถือล็อกระหว่างรอ */
@Service
@RequiredArgsConstructor
public class EventDraftService {

    private final EventRepository eventRepository;
    private final UserAccountRepository userAccountRepository;
    private final EventImageService eventImageService;
    private final TransactionOperations transaction;
    private final EventCancellationRuleRepository eventCancellationRuleRepository;

    private record Saved(Event event, List<EventCancellationRule> ruleList) {
    }

    public OrganizerEvent create(UUID organizerId, EventCreate form) {
        requireDateOrder(form.startDate(), form.endDate());
        List<CancellationPolicyRule> policy = form.cancellationPolicy() == null
                ? List.of() : latestFirst(form.cancellationPolicy());
        requireValidPolicy(policy);
        String imageKey = trimToNull(form.imageKey());
        if (imageKey != null) {
            eventImageService.requireAttachable(organizerId, imageKey);
        }
        return view(transaction.execute(status -> insert(organizerId, form, imageKey, policy)));
    }

    public OrganizerEvent update(UUID organizerId, UUID id, EventUpdate form) {
        String imageKey = trimToNull(form.imageKey());
        if (imageKey != null) {
            eventImageService.requireAttachable(organizerId, imageKey);
        }
        return view(transaction.execute(status -> apply(organizerId, id, form)));
    }

    private Saved insert(UUID organizerId, EventCreate form, String imageKey,
                         List<CancellationPolicyRule> policy) {
        UserAccount organizer = userAccountRepository.findById(organizerId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        Event event = new Event();
        event.setCode("EV-%04d".formatted(eventRepository.findLastCodeNumber() + 1));
        event.setOrganizer(organizer);
        event.setName(form.name().trim());
        event.setDescription(trimToNull(form.description()));
        event.setLocation(trimToNull(form.location()));
        event.setCategory(trimToNull(form.category()));
        event.setStartDate(form.startDate());
        event.setEndDate(form.endDate());
        event.setImageKey(imageKey);
        event.setBookingMode(form.mode());
        if (form.invoiceMode() != null) {
            event.setInvoiceMode(form.invoiceMode());
        }
        event.setOpenTime(form.openTime());
        try {
            eventRepository.saveAndFlush(event);
        } catch (DataIntegrityViolationException failure) {
            // สองคนสร้างพร้อมกันจะได้เลขเดียวกัน unique key กันไว้ ให้ส่งใหม่
            throw new BusinessException(HttpStatus.CONFLICT, "มีการสร้าง Event พร้อมกัน กรุณาส่งอีกครั้ง");
        }
        return new Saved(event, addRule(event, policy));
    }

    private Saved apply(UUID organizerId, UUID id, EventUpdate form) {
        // ล็อกแถวเดียวกับการส่งตรวจและการอนุมัติ ไม่ให้ข้อมูลเปลี่ยนระหว่างที่สถานะกำลังเปลี่ยน
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(id), organizerId);

        String location = form.location() == null ? event.getLocation() : trimToNull(form.location());
        LocalDate startDate = form.startDate() == null ? event.getStartDate() : form.startDate();
        LocalDate endDate = form.endDate() == null ? event.getEndDate() : form.endDate();
        // ยังไม่ได้ตรวจจากข้อมูลการจอง จึงถือว่า Event ที่เปิดจองแล้วอาจมีคนจอง
        if (event.getStatus() != Event.Status.DRAFT && (!Objects.equals(location, event.getLocation())
                || !Objects.equals(startDate, event.getStartDate())
                || !Objects.equals(endDate, event.getEndDate()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว แก้วันจัดงานหรือสถานที่ไม่ได้");
        }
        if (form.startDate() != null || form.endDate() != null) {
            requireDateOrder(startDate, endDate);
        }
        List<EventCancellationRule> ruleList =
                eventCancellationRuleRepository.findByEvent_IdOrderByDaysBeforeDesc(id);
        List<CancellationPolicyRule> policy = form.cancellationPolicy() == null
                ? null : latestFirst(form.cancellationPolicy());
        boolean policyChanged = policy != null && !policy.equals(toPolicy(ruleList));
        boolean modeChanged = form.mode() != null && form.mode() != event.getBookingMode();
        if (event.getStatus() != Event.Status.DRAFT && (modeChanged || policyChanged)) {
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว เปลี่ยนโหมดการจองหรือเงื่อนไขยกเลิกไม่ได้");
        }
        if (policyChanged) {
            requireValidPolicy(policy);
        }

        if (form.name() != null) {
            event.setName(form.name().trim());
        }
        if (form.description() != null) {
            event.setDescription(trimToNull(form.description()));
        }
        if (form.imageKey() != null) {
            event.setImageKey(trimToNull(form.imageKey()));
        }
        event.setLocation(location);
        if (form.category() != null) {
            event.setCategory(trimToNull(form.category()));
        }
        event.setStartDate(startDate);
        event.setEndDate(endDate);
        if (modeChanged) {
            event.setBookingMode(form.mode());
        }
        // เปลี่ยนได้ตลอด มีผลกับการจองที่พร้อมเรียกเก็บหลังจากนี้ ใบแจ้งหนี้ที่ออกแล้วไม่เปลี่ยน
        if (form.invoiceMode() != null) {
            event.setInvoiceMode(form.invoiceMode());
        }
        // เวลาเปิดงานเปลี่ยนได้ตลอด job ไม่เข้าร่วมอ่านค่าล่าสุดตอนตัดสิน ส่ง null คงค่าเดิม
        if (form.openTime() != null) {
            event.setOpenTime(form.openTime());
        }
        eventRepository.save(event);
        if (policyChanged) {
            eventCancellationRuleRepository.deleteByEventId(id);
            ruleList = addRule(event, policy);
        }
        return new Saved(event, ruleList);
    }

    private List<EventCancellationRule> addRule(Event event, List<CancellationPolicyRule> policy) {
        return eventCancellationRuleRepository.saveAll(policy.stream().map(term -> {
            EventCancellationRule rule = new EventCancellationRule();
            rule.setEvent(event);
            rule.setDaysBefore(term.daysBefore());
            rule.setRefundPercent(term.refundPercent());
            return rule;
        }).toList());
    }

    private static List<CancellationPolicyRule> latestFirst(List<CancellationPolicyRule> policy) {
        return policy.stream()
                .sorted(Comparator.comparing(CancellationPolicyRule::daysBefore).reversed())
                .toList();
    }

    private static List<CancellationPolicyRule> toPolicy(List<EventCancellationRule> ruleList) {
        return ruleList.stream()
                .map(rule -> new CancellationPolicyRule(rule.getDaysBefore(), rule.getRefundPercent()))
                .toList();
    }

    /** policy ต้องเรียงจาก daysBefore มากไปน้อยมาแล้ว */
    private static void requireValidPolicy(List<CancellationPolicyRule> policy) {
        for (int index = 1; index < policy.size(); index++) {
            CancellationPolicyRule earlier = policy.get(index - 1);
            CancellationPolicyRule later = policy.get(index);
            if (earlier.daysBefore().equals(later.daysBefore())) {
                throw new BusinessException("เงื่อนไขยกเลิกมีจำนวนวันซ้ำกัน");
            }
            if (later.refundPercent() > earlier.refundPercent()) {
                throw new BusinessException("ยกเลิกช้ากว่าต้องไม่ได้เงินคืนมากกว่า");
            }
        }
    }

    private static void requireDateOrder(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new BusinessException("วันสิ้นสุดต้องไม่ก่อนวันเริ่ม");
        }
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private OrganizerEvent view(Saved saved) {
        Event event = saved.event();
        return new OrganizerEvent(event.getId(), event.getCode(), event.getStatus(), event.getName(),
                event.getDescription(), event.getLocation(), event.getStartDate(), event.getEndDate(),
                event.getImageKey(), eventImageService.url(event.getImageKey()), event.getBookingMode(),
                toPolicy(saved.ruleList()), event.getInvoiceMode(), event.getOpenTime(),
                event.getCategory());
    }
}
