package com.event.backend.modules.invoice.dto;

public record OrganizerProfileView(boolean vatRegistered, String taxId, String bankName,
                                   String bankAccountName, String bankAccountNumber, String promptPayId) {
}
