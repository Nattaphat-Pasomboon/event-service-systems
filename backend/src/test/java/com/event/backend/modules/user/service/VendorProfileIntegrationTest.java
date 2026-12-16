package com.event.backend.modules.user.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.dto.TokenResponse;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.payment.PaymentFixture;
import com.event.backend.modules.user.dto.VendorProfileUpdate;
import com.event.backend.modules.user.dto.VendorProfileView;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** ใช้ MySQL จริง: สมัคร แก้โปรไฟล์ร้าน แล้วอ่านกลับผ่านบัญชีของตัวเอง */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
@Transactional
class VendorProfileIntegrationTest {

    @Autowired
    AuthService authService;
    @Autowired
    VendorProfileService service;
    @Autowired
    EntityManager entityManager;
    @Autowired
    ShopImageService shopImageService;
    @MockitoBean
    ImageStore imageStore;
    @Autowired
    VendorProfileRepository vendorProfileRepository;

    @Test
    void vendorEditsShopAndContactAndReadsThemBack() {
        TokenResponse vendor = register(RegisterRequest.Role.VENDOR, "ร้านเดิม");
        assertThat(vendor.account().vendorProfile().shopName()).isEqualTo("ร้านเดิม");
        UUID id = vendor.account().id();

        VendorProfileView saved = service.update(id, new VendorProfileUpdate("  ร้านใหม่ ", "ขายของ",
                "อาหาร", " สมชาย ", "0899999999", null));
        entityManager.flush();
        entityManager.clear();

        assertThat(saved.shopName()).isEqualTo("ร้านใหม่");
        assertThat(authService.findAccount(id)).satisfies(account -> {
            assertThat(account.displayName()).isEqualTo("สมชาย");
            assertThat(account.phone()).isEqualTo("0899999999");
            assertThat(account.vendorProfile()).isEqualTo(saved);
        });
    }

    @Test
    void omittedOptionalFieldsAreCleared() {
        UUID id = register(RegisterRequest.Role.VENDOR, "ร้าน").account().id();
        service.update(id, new VendorProfileUpdate("ร้าน", "ขายของ", "อาหาร", "ชื่อ", "08", null));

        VendorProfileView cleared = service.update(id, new VendorProfileUpdate("ร้าน", "  ", null, "ชื่อ", "08", null));

        assertThat(cleared.description()).isNull();
        assertThat(cleared.productCategory()).isNull();
    }

    @Test
    void shopImageIsSavedOnlyWhenItBelongsToTheVendor() {
        UUID id = register(RegisterRequest.Role.VENDOR, "ร้าน").account().id();
        String key = FileKeySpace.SHOP_IMAGE.create(id, "png");
        when(imageStore.uploadedAt(key)).thenReturn(Optional.of(Instant.now()));
        when(imageStore.url(key)).thenReturn("http://signed");

        VendorProfileView saved = service.update(id,
                new VendorProfileUpdate("ร้าน", null, null, "ชื่อ", "08", key));
        entityManager.flush();
        entityManager.clear();

        assertThat(saved.imageUrl()).isEqualTo("http://signed");
        assertThat(authService.findAccount(id).vendorProfile().imageKey()).isEqualTo(key);
        // job ลบไฟล์ค้างใช้รายการนี้ตัดสินว่าจะเก็บรูปไหน
        assertThat(vendorProfileRepository.findImageKey()).contains(key);

        String othersKey = FileKeySpace.SHOP_IMAGE.create(UUID.randomUUID(), "png");
        assertThatThrownBy(() -> service.update(id,
                new VendorProfileUpdate("ร้าน", null, null, "ชื่อ", "08", othersKey)))
                .isInstanceOf(BusinessException.class);
        assertThat(service.update(id, new VendorProfileUpdate("ร้าน", null, null, "ชื่อ", "08", null)).imageKey())
                .isNull();
    }

    @Test
    void uploadIsForVendorAndChecksTypeAndSize() {
        UUID vendor = register(RegisterRequest.Role.VENDOR, "ร้าน").account().id();
        UUID organizer = register(RegisterRequest.Role.ORGANIZER, null).account().id();

        assertThat(shopImageService.upload(vendor, image(PaymentFixture.PNG))).startsWith("shop/" + vendor + "/");
        assertThatThrownBy(() -> shopImageService.upload(organizer, image(PaymentFixture.PNG)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> shopImageService.upload(vendor, image(PaymentFixture.PDF)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("WebP");
        assertThatThrownBy(() -> shopImageService.upload(vendor, image(new byte[2 * 1024 * 1024 + 1])))
                .isInstanceOf(BusinessException.class).hasMessageContaining("2 MB");
    }

    private static MockMultipartFile image(byte[] content) {
        return new MockMultipartFile("file", "shop.png", "image/png", content);
    }

    @Test
    void organizerHasNoShopProfile() {
        assertThat(register(RegisterRequest.Role.ORGANIZER, null).account().vendorProfile()).isNull();
    }

    private TokenResponse register(RegisterRequest.Role role, String shopName) {
        return authService.register(new RegisterRequest(role, UUID.randomUUID() + "@example.com", "password123",
                "ผู้สมัคร", "0800000000", shopName));
    }
}
