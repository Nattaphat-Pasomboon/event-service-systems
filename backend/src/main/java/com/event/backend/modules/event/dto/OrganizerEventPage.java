package com.event.backend.modules.event.dto;

import java.util.List;

public record OrganizerEventPage(List<OrganizerEventSummary> itemList, int page, int size,
                                 long totalElement, int totalPage) {
}
