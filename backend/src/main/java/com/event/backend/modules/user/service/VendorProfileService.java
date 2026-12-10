package com.event.backend.modules.user.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.user.dto.VendorProfileUpdate;
import com.event.backend.modules.user.dto.VendorProfileView;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.UserAccountRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** ผู้ค้าแก้โปรไฟล์ร้านของตัวเอง 1 บัญชีมีร้านเดียว */
@Service
@RequiredArgsConstructor
public class VendorProfileService {

    private final UserAccountRepository userAccountRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final ShopImageService shopImageService;

    /** ล็อกแถวบัญชีก่อน บันทึกพร้อมกันของบัญชีที่ยังไม่มีโปรไฟล์จะได้ไม่สร้างซ้ำ */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public VendorProfileView update(UUID vendorId, VendorProfileUpdate request) {
        UserAccount account = userAccountRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        VendorProfile profile = vendorProfileRepository.findByUser_Id(vendorId).orElseGet(() -> {
            VendorProfile created = new VendorProfile();
            created.setUser(account);
            return created;
        });
        String imageKey = trimToNull(request.imageKey());
        if (imageKey != null) {
            shopImageService.requireAttachable(vendorId, imageKey);
        }
        profile.setImageKey(imageKey);
        profile.setShopName(request.shopName().strip());
        profile.setDescription(trimToNull(request.description()));
        profile.setProductCategory(trimToNull(request.productCategory()));
        account.setDisplayName(request.contactName().strip());
        account.setPhone(request.phone().strip());
        vendorProfileRepository.save(profile);
        return VendorProfileView.from(profile, account, shopImageService.url(imageKey));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
