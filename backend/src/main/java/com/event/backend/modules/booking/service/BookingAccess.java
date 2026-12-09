package com.event.backend.modules.booking.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

public final class BookingAccess {

    private BookingAccess() {
    }

    /** ตอบ 404 เหมือนกันทั้งไม่พบและไม่ใช่เจ้าของงาน */
    public static Booking requireOwned(Optional<Booking> found, UUID organizerId) {
        return found
                .filter(booking -> booking.getEvent().getOrganizer() != null
                        && organizerId.equals(booking.getEvent().getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจอง"));
    }
}
