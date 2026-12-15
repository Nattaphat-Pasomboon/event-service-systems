package com.event.backend.modules.audit.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.audit.repository.AuditLogRepository;
import com.event.backend.modules.user.entity.UserAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    public enum AccountAction { ACCOUNT_REGISTER, ACCOUNT_LOGIN, ADMIN_CREATE }

    public enum AdminAccountAction { ACCOUNT_SUSPEND, ACCOUNT_REACTIVATE }

    public enum OrganizerAction { ORGANIZER_DOCUMENT_VIEW, ORGANIZER_CHECKLIST_UPDATE,
        ORGANIZER_APPROVE, ORGANIZER_REJECT }

    public enum EventAction {
        EVENT_APPROVE, EVENT_REJECT, EVENT_SUBMIT, EVENT_CANCEL, EVENT_CLOSE, EVENT_COMPLETE
    }

    public enum AppealAction { APPEAL_ATTACHMENT_VIEW, APPEAL_ACCEPT, APPEAL_REJECT }

    public enum DisputeAction {
        DISPUTE_NOTE, DISPUTE_MONITOR, DISPUTE_ESCALATE, DISPUTE_RESOLVE,
        DISPUTE_SLIP_UPLOAD, DISPUTE_EVIDENCE_VIEW
    }

    public enum ProfileAction { PAYMENT_CHANNEL_CHANGE }

    private static final List<String> ACTION_NAME_LIST = Stream.<Enum<?>[]>of(AccountAction.values(),
                    AdminAccountAction.values(), OrganizerAction.values(), EventAction.values(),
                    AppealAction.values(), DisputeAction.values(), ProfileAction.values())
            .flatMap(Arrays::stream)
            .map(Enum::name)
            .toList();

    private final AuditLogRepository auditLogRepository;

    /** ชื่อการกระทำทั้งหมดที่ระบบบันทึกได้ */
    public static List<String> actionNameList() {
        return ACTION_NAME_LIST;
    }

    // MANDATORY: log ต้องอยู่ใน transaction เดียวกับงานที่บันทึก จะได้ไม่มี log ของงานที่ rollback
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAccountAction(UserAccount account, AccountAction action) {
        save(account, action.name(), "USER_ACCOUNT", account.getId(), null, "role " + account.getRole().name());
    }

    /** การกระทำของ Admin ต่อบัญชีคนอื่น (actor เป็น Admin ส่วน target เป็นบัญชีที่ถูกกระทำ) */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAdminAccountAction(UserAccount admin, UUID userId, AdminAccountAction action, String detail) {
        save(admin, action.name(), "USER_ACCOUNT", userId, null, detail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordOrganizerAction(UserAccount actor, UUID requestId, String requestCode,
                                      OrganizerAction action, String detail) {
        save(actor, action.name(), "ORGANIZER_REQUEST", requestId, requestCode, detail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordEventAction(UserAccount actor, UUID eventId, String eventCode,
                                  EventAction action, String detail) {
        save(actor, action.name(), "EVENT", eventId, eventCode, detail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAppealAction(UserAccount actor, UUID appealId, String appealCode,
                                   AppealAction action, String detail) {
        save(actor, action.name(), "APPEAL", appealId, appealCode, detail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDisputeAction(UserAccount actor, UUID caseId, String caseCode,
                                    DisputeAction action, String detail) {
        save(actor, action.name(), "TRANSACTION_CASE", caseId, caseCode, detail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordProfileAction(UserAccount actor, UUID userId, ProfileAction action, String detail) {
        save(actor, action.name(), "ORGANIZER_PROFILE", userId, null, detail);
    }

    private void save(UserAccount actor, String action, String targetType, UUID targetId,
                      String targetCode, String detail) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setTargetCode(targetCode);
        log.setDetail(detail);
        log.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        auditLogRepository.save(log);
    }
}
