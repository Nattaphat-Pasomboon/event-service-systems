package com.event.backend.modules.booking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** reason ต้องมีเมื่อปฏิเสธ และต้องไม่ส่งเมื่ออนุมัติ */
public record BookingDecision(@NotNull Decision decision, @Size(max = 500) String reason) {

    public enum Decision { APPROVE, REJECT }
}
