package com.event.backend.modules.admin.dto;

import java.util.List;

public record UserPage(List<UserSummary> itemList, int page, int size, long totalElement, int totalPage) {
}
