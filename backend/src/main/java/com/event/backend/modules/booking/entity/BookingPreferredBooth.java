package com.event.backend.modules.booking.entity;

import com.event.backend.modules.event.entity.EventBooth;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

/** event_id และ zone_id ต้องตรงกับการจองและบูธ ฐานข้อมูลบังคับด้วย foreign key */
@Entity
@Table(name = "booking_preferred_booth")
@Getter
@Setter
@NoArgsConstructor
public class BookingPreferredBooth {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "zone_id", nullable = false)
    private UUID zoneId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booth_id", nullable = false)
    private EventBooth booth;

    /** 1-3 ยิ่งน้อยยิ่งอยากได้ */
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(nullable = false)
    private int priority;
}
