package com.event.backend.modules.penalty.dto;

import java.util.List;

public record BookingAppealPage(List<BookingAppealView> itemList, int page, int size, long totalElement,
                                int totalPage) {
}
