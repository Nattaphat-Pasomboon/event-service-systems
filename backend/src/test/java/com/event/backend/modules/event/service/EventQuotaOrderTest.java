package com.event.backend.modules.event.service;

import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class EventQuotaOrderTest {

    private final EventBoothRepository boothRepository = mock(EventBoothRepository.class);
    private final EventDiscoveryService service = new EventDiscoveryService(mock(EventRepository.class),
            boothRepository, mock(EventZoneRepository.class), mock(EventCancellationRuleRepository.class),
            mock(EventImageService.class), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    /** สลับลำดับแล้วการจัดสรรบูธที่แทรกกลางจะทำให้โซนเต็มรับจองเกินได้ */
    @Test
    void unallocatedBookingsAreCountedBeforeFreeBooths() {
        service.availableInZone(UUID.randomUUID(), UUID.randomUUID());

        InOrder order = inOrder(boothRepository);
        order.verify(boothRepository).countUnallocatedByZone(any(), any());
        order.verify(boothRepository).countUnheldByZone(any(), any(), any());
    }
}
