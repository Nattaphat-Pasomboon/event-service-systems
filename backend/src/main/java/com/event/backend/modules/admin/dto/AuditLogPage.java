package com.event.backend.modules.admin.dto;

import java.util.List;

public record AuditLogPage(List<AuditLogEntry> itemList, int page, int size, long totalElement, int totalPage) {
}
