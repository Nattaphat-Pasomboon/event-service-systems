package com.event.backend.modules.invoice.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.invoice.dto.OrganizerProfileView;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizerProfileService {

    private final OrganizerProfileRepository profileRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public OrganizerProfileView get(UUID organizerId) {
        return profileRepository.findById(organizerId).map(OrganizerProfileService::view)
                .orElse(new OrganizerProfileView(false, null, null, null, null, null));
    }

    /**
     * ข้อมูล VAT มีผลกับใบแจ้งหนี้ที่ออกต่อจากนี้ ใบที่ออกแล้วเก็บข้อมูล ณ วันที่ออกไว้
     * ส่วนช่องทางรับเงินใช้ค่าล่าสุดเสมอ รวมถึงใบที่ออกแล้ว
     */
    @Transactional
    public OrganizerProfileView update(UUID organizerId, OrganizerProfileForm form) {
        boolean vat = Boolean.TRUE.equals(form.vatRegistered());
        if (vat && form.taxId() == null) {
            throw new BusinessException("ผู้จัดงานที่จด VAT ต้องระบุเลขผู้เสียภาษี");
        }
        OrganizerProfile profile = profileRepository.findById(organizerId)
                .orElseGet(() -> new OrganizerProfile(organizerId));
        profile.setVatRegistered(vat);
        profile.setTaxId(form.taxId());
        String bankName = form.bankName();
        String accountName = form.bankAccountName();
        boolean anyBank = bankName != null || accountName != null || form.bankAccountNumber() != null;
        boolean wholeBank = bankName != null && accountName != null && form.bankAccountNumber() != null;
        if (anyBank && !wholeBank) {
            throw new BusinessException("บัญชีธนาคารต้องระบุชื่อธนาคาร ชื่อบัญชี และเลขบัญชีให้ครบ");
        }
        // เคยมีช่องทางแล้วห้ามเอาออกจนหมด ใบแจ้งหนี้ที่ค้างอยู่จะไม่มีที่ให้ผู้ค้าโอน
        if (profile.canReceivePayment() && !wholeBank && form.promptPayId() == null) {
            throw new BusinessException("ต้องมีช่องทางรับเงินอย่างน้อยหนึ่งทาง");
        }
        // เทียบด้วยค่าเต็ม ข้อความที่ปิดเลขแล้วอาจเหมือนกันทั้งที่เป็นคนละบัญชี
        boolean channelChanged = !Objects.equals(profile.getBankName(), bankName)
                || !Objects.equals(profile.getBankAccountName(), accountName)
                || !Objects.equals(profile.getBankAccountNumber(), form.bankAccountNumber())
                || !Objects.equals(profile.getPromptPayId(), form.promptPayId());
        String before = describe(profile);
        profile.setBankName(bankName);
        profile.setBankAccountName(accountName);
        profile.setBankAccountNumber(form.bankAccountNumber());
        profile.setPromptPayId(form.promptPayId());
        if (channelChanged) {
            recordChannelChange(organizerId, "จาก " + before + " เป็น " + describe(profile));
        }
        return view(profileRepository.save(profile));
    }

    private static OrganizerProfileView view(OrganizerProfile profile) {
        return new OrganizerProfileView(profile.isVatRegistered(), profile.getTaxId(), profile.getBankName(),
                profile.getBankAccountName(), profile.getBankAccountNumber(), profile.getPromptPayId());
    }

    /** ใบแจ้งหนี้ที่ค้างอยู่ชี้ไปบัญชีใหม่ทันที จึงต้องตรวจย้อนหลังได้และให้เจ้าของบัญชีรู้ตัว */
    private void recordChannelChange(UUID organizerId, String change) {
        UserAccount organizer = userAccountRepository.findById(organizerId).orElseThrow();
        auditLogService.recordProfileAction(organizer, organizerId,
                AuditLogService.ProfileAction.PAYMENT_CHANNEL_CHANGE, change);
        eventPublisher.publishEvent(new PaymentChannelNotice(organizer.getEmail(),
                organizer.getDisplayName(), change));
    }

    /** เลขแสดงแค่ 4 ตัวท้าย พร้อมเพย์อาจเป็นเลขบัตรประชาชน */
    private static String describe(OrganizerProfile profile) {
        String bank = profile.hasBankAccount()
                ? "%s %s ลงท้าย %s".formatted(profile.getBankName(), profile.getBankAccountName(),
                        last4(profile.getBankAccountNumber()))
                : "ไม่มี";
        String promptPay = profile.getPromptPayId() == null ? "ไม่มี" : "ลงท้าย " + last4(profile.getPromptPayId());
        return "[บัญชีธนาคาร: %s, พร้อมเพย์: %s]".formatted(bank, promptPay);
    }

    private static String last4(String number) {
        return number.substring(number.length() - 4);
    }
}
