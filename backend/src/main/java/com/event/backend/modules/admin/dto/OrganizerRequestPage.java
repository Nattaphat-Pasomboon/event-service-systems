package com.event.backend.modules.admin.dto;

import java.util.List;

public record OrganizerRequestPage(List<OrganizerRequestSummary> itemList, int page, int size,
                                   long totalElement, int totalPage) {
}
