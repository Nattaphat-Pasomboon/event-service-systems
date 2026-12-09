package com.event.backend.modules.booking.repository;

import com.event.backend.modules.booking.entity.BookingPreferredBooth;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BookingPreferredBoothRepository extends JpaRepository<BookingPreferredBooth, UUID> {

    @EntityGraph(attributePaths = "booth")
    List<BookingPreferredBooth> findByBooking_IdInOrderByPriority(Collection<UUID> bookingId);
}
