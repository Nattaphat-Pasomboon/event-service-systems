package com.event.backend.modules.admin.dto;

import java.util.List;

public record EventApprovalPage(List<EventApprovalSummary> itemList, int page, int size,
                                long totalElement, int totalPage) {
}
