package com.event.backend.modules.organizer.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FileUploadService {

    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore encryptedFileStore;
    private final OrganizerRequestRepository organizerRequestRepository;
    private final Clock clock;

    public FileUploadResponse upload(UUID userId, MultipartFile file) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        OrganizerApplicant.require(account);
        byte[] content = UploadPolicy.read(file);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));
        String key = FileKeySpace.ORGANIZER_DOCUMENT.create(userId, type.extension());
        UploadPolicy.storeWithinLimit(encryptedFileStore, FileKeySpace.ORGANIZER_DOCUMENT.prefix(userId),
                () -> organizerRequestRepository.findDocumentKeyByUserId(userId), key,
                () -> encryptedFileStore.put(key, content), clock);
        return new FileUploadResponse(key);
    }
}
