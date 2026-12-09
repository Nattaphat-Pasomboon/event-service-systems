package com.event.backend.modules.invoice.repository;

import com.event.backend.modules.invoice.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    boolean existsByBooking_Id(UUID bookingId);
}
