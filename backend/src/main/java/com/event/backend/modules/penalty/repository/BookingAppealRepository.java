package com.event.backend.modules.penalty.repository;

import com.event.backend.modules.penalty.entity.BookingAppeal;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface BookingAppealRepository extends JpaRepository<BookingAppeal, UUID> {

    @EntityGraph(attributePaths = {"vendor"})
    Page<BookingAppeal> findByStatus(BookingAppeal.Status status, Pageable pageable);

    @EntityGraph(attributePaths = {"vendor"})
    Optional<BookingAppeal> findWithVendorById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from BookingAppeal a where a.id = :id")
    Optional<BookingAppeal> findByIdForUpdate(@Param("id") UUID id);

    Optional<BookingAppeal> findFirstByVendor_IdOrderByCreatedAtDesc(UUID vendorId);

    boolean existsByVendor_IdAndStatus(UUID vendorId, BookingAppeal.Status status);
}
