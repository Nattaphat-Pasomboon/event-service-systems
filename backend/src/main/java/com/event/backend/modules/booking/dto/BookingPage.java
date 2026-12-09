package com.event.backend.modules.booking.dto;

import java.util.List;

public record BookingPage(List<BookingView> itemList, int page, int size, long totalElement, int totalPage) {
}
