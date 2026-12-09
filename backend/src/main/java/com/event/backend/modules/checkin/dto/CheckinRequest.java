package com.event.backend.modules.checkin.dto;

import jakarta.validation.constraints.Size;

import java.util.UUID;

/** สแกน QR ส่ง qrToken หรือติ๊กชื่อในรายการส่ง bookingId ต้องมีอย่างใดอย่างหนึ่งเท่านั้น */
public record CheckinRequest(@Size(max = 100) String qrToken, UUID bookingId) {
}
