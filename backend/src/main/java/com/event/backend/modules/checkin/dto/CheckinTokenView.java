package com.event.backend.modules.checkin.dto;

import java.util.UUID;

/** token คือรหัสที่หน้าเว็บนำไปวาดเป็น QR ให้ทีมงานสแกน เก็บเป็นความลับ */
public record CheckinTokenView(UUID bookingId, String token) {
}
