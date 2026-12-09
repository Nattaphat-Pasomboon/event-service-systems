package com.event.backend.modules.invoice.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.invoice.dto.OrganizerProfileForm;
import com.event.backend.modules.invoice.dto.OrganizerProfileView;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizerProfileService {

    private final OrganizerProfileRepository profileRepository;

    @Transactional(readOnly = true)
    public OrganizerProfileView get(UUID organizerId) {
        return profileRepository.findById(organizerId).map(OrganizerProfileService::view)
                .orElse(new OrganizerProfileView(false, null));
    }

    /** แก้มีผลกับใบแจ้งหนี้ที่ออกต่อจากนี้ ใบที่ออกแล้วเก็บข้อมูล ณ วันที่ออกไว้ */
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
        return view(profileRepository.save(profile));
    }

    private static OrganizerProfileView view(OrganizerProfile profile) {
        return new OrganizerProfileView(profile.isVatRegistered(), profile.getTaxId());
    }
}
