package com.event.backend.modules.invoice.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record InvoiceCreate(@NotNull UUID bookingId) {
}
