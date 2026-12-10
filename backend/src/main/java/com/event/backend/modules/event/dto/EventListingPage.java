package com.event.backend.modules.event.dto;

import java.util.List;

public record EventListingPage(List<EventListing> itemList, int page, int size,
                               long totalElement, int totalPage) {
}
