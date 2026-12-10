package com.event.backend.modules.user.dto;

import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;

public record VendorProfileView(String shopName, String description, String productCategory,
                                String contactName, String phone, String imageKey, String imageUrl) {

    public static VendorProfileView from(VendorProfile profile, UserAccount account, String imageUrl) {
        return new VendorProfileView(profile.getShopName(), profile.getDescription(), profile.getProductCategory(),
                account.getDisplayName(), account.getPhone(), profile.getImageKey(), imageUrl);
    }
}
