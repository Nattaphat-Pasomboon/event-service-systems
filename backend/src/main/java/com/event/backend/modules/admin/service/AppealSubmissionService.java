package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.admin.dto.AppealSubmitted;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.entity.AppealAttachment;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** ผู้ใช้ที่ถูกระงับยื่นอุทธรณ์ ยื่นได้ 1 ครั้งต่อ 1 การระงับ พร้อมหลักฐานไม่เกิน 3 ไฟล์ */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppealSubmissionService {

    public static final int MAX_FILE = 3;
    public static final int MAX_FILE_MEGABYTE = 3;
    public static final int MAX_REASON_LENGTH = 2000;

    private final UserAccountRepository userAccountRepository;
    private final AccountSuspensionRepository accountSuspensionRepository;
    private final AppealRepository appealRepository;
    private final EncryptedFileStore encryptedFileStore;
    private final TransactionOperations transaction;

    private record Upload(String key, byte[] content) {
    }

    public AppealSubmitted submit(UUID userId, String reason, List<MultipartFile> fileList) {
        String message = reason == null ? "" : reason.strip();
        if (message.isEmpty()) {
            throw new BusinessException("ต้องระบุเหตุผลในการอุทธรณ์");
        }
        if (message.length() > MAX_REASON_LENGTH) {
            throw new BusinessException("เหตุผลต้องยาวไม่เกิน " + MAX_REASON_LENGTH + " ตัวอักษร");
        }
        List<MultipartFile> attached = fileList == null ? List.of()
                : fileList.stream().filter(file -> file != null && !file.isEmpty()).toList();
        if (attached.size() > MAX_FILE) {
            throw new BusinessException("แนบหลักฐานได้ไม่เกิน " + MAX_FILE + " ไฟล์");
        }
        // ตรวจสิทธิ์ก่อนเขียนไฟล์ ผู้ใช้ที่ยื่นไม่ได้จะได้ไม่มีไฟล์ค้างใน MinIO แล้วตรวจซ้ำหลังล็อกบัญชี
        requireAppealable(userId);
        List<Upload> uploadList = attached.stream().map(file -> prepare(userId, file)).toList();

        List<String> writtenKeyList = new ArrayList<>();
        try {
            // เขียนไฟล์นอก transaction ถ้า MinIO ช้าจะไม่ถือ connection และล็อกบัญชีค้างไว้
            for (Upload upload : uploadList) {
                encryptedFileStore.put(upload.key(), upload.content());
                writtenKeyList.add(upload.key());
            }
            return transaction.execute(status -> save(userId, message, writtenKeyList));
        } catch (RuntimeException failure) {
            writtenKeyList.forEach(this::discard);
            throw failure;
        }
    }

    private Upload prepare(UUID userId, MultipartFile file) {
        byte[] content = UploadPolicy.read(file, MAX_FILE_MEGABYTE);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));
        return new Upload(FileKeySpace.APPEAL.create(userId, type.extension()), content);
    }

    private void requireAppealable(UUID userId) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        AccountSuspension suspension = currentSuspension(account);
        if (appealRepository.existsBySuspension_Id(suspension.getId())) {
            throw new BusinessException(HttpStatus.CONFLICT, "ยื่นอุทธรณ์การระงับนี้ไปแล้ว");
        }
    }

    private AccountSuspension currentSuspension(UserAccount account) {
        if (account.getStatus() == UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "บัญชีนี้ไม่ได้ถูกระงับ จึงไม่ต้องอุทธรณ์");
        }
        return accountSuspensionRepository.findByUser_IdAndLiftedAtIsNull(account.getId()).stream()
                .max(Comparator.comparing(AccountSuspension::getSuspendedAt))
                .orElseThrow(() -> new BusinessException(HttpStatus.CONFLICT, "ไม่พบการระงับที่อุทธรณ์ได้"));
    }

    private AppealSubmitted save(UUID userId, String message, List<String> keyList) {
        // ล็อกบัญชีก่อนอ่านอย่างอื่น กดส่งซ้ำพร้อมกันแล้วได้คำอุทธรณ์เดียว (ลำดับเดียวกับการระงับ/ตัดสิน)
        UserAccount account = userAccountRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        AccountSuspension suspension = currentSuspension(account);
        if (appealRepository.existsBySuspension_Id(suspension.getId())) {
            throw new BusinessException(HttpStatus.CONFLICT, "ยื่นอุทธรณ์การระงับนี้ไปแล้ว");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Appeal appeal = new Appeal();
        appeal.setCode("AP-%04d".formatted(appealRepository.findLastCodeNumber() + 1));
        appeal.setSuspension(suspension);
        appeal.setMessage(message);
        appeal.setCreatedAt(now);
        for (String key : keyList) {
            AppealAttachment attachment = new AppealAttachment();
            attachment.setAppeal(appeal);
            attachment.setFileKey(key);
            attachment.setUploadedAt(now);
            appeal.getAttachmentList().add(attachment);
        }
        try {
            appealRepository.saveAndFlush(appeal);
        } catch (DataIntegrityViolationException failure) {
            // บัญชีสองบัญชียื่นพร้อมกันจะได้เลขเดียวกัน unique key กันไว้ ให้ส่งใหม่
            throw new BusinessException(HttpStatus.CONFLICT, "มีคำอุทธรณ์เข้ามาพร้อมกัน กรุณาส่งอีกครั้ง");
        }
        return new AppealSubmitted(appeal.getId(), appeal.getCode(), appeal.getStatus(), keyList.size(), now);
    }

    private void discard(String key) {
        try {
            encryptedFileStore.delete(key);
        } catch (BusinessException failure) {
            // store บันทึก log แล้ว ไฟล์ที่ลบไม่ได้ต้องไม่บังข้อผิดพลาดจริง
        }
    }
}
