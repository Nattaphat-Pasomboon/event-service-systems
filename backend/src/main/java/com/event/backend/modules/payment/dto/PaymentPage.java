package com.event.backend.modules.payment.dto;

import java.util.List;

public record PaymentPage(List<PaymentView> itemList, int page, int size, long totalElement, int totalPage) {
}
