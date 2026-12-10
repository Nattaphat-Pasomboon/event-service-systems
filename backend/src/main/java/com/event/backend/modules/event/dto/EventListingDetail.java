package com.event.backend.modules.event.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;

/** ข้อมูลชุดเดียวกับในรายการ เพิ่มคำอธิบายและบูธรายโซน */
public record EventListingDetail(@JsonUnwrapped EventListing event, String description,
                                 List<ZoneAvailability> zoneList) {
}
