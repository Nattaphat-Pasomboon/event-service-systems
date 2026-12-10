package com.event.backend.modules.refund.dto;

import java.util.List;

public record RefundPage(List<RefundView> itemList, int page, int size, long totalElement, int totalPage) {
}
