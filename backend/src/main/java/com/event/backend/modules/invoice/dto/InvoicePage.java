package com.event.backend.modules.invoice.dto;

import java.util.List;

public record InvoicePage(List<InvoiceDetail> itemList, int page, int size, long totalElement, int totalPage) {
}
