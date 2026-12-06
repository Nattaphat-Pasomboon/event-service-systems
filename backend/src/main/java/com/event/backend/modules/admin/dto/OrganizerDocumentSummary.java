package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.OrganizerDocument;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrganizerDocumentSummary(UUID id, OrganizerDocument.Type type, LocalDateTime uploadedAt) {
}
