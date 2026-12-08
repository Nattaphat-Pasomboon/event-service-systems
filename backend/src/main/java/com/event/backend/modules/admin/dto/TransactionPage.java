package com.event.backend.modules.admin.dto;

import java.util.List;

public record TransactionPage(List<TransactionSummary> itemList, int page, int size, long totalElement,
                              int totalPage) {
}
