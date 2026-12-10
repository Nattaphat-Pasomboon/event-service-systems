package com.event.backend.modules.event.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ZoneAvailability(UUID id, String name, BigDecimal price, long totalBoothCount,
                               long availableBoothCount) {
}
