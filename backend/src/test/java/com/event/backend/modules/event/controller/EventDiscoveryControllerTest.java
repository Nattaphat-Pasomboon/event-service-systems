package com.event.backend.modules.event.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.service.EventDiscoveryService;
import com.event.backend.modules.event.service.FloorPlanService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventDiscoveryControllerTest {

    private final EventDiscoveryService discoveryService = mock(EventDiscoveryService.class);
    private final FloorPlanService floorPlanService = mock(FloorPlanService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new EventDiscoveryController(discoveryService, floorPlanService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void publicEventsSearchesByNameLocationAndDateLikeEvents() throws Exception {
        for (String path : new String[]{"/public/events", "/events"}) {
            mockMvc.perform(get(path).param("q", "ตลาดนัด").param("date", "2026-12-20").param("page", "2"))
                    .andExpect(status().isOk());
        }

        verify(discoveryService, org.mockito.Mockito.times(2))
                .search("ตลาดนัด", LocalDate.of(2026, 12, 20), null, 2, 20);
    }

    @Test
    void publicDetailAndLayoutUseTheVisitorView() throws Exception {
        java.util.UUID id = java.util.UUID.randomUUID();

        mockMvc.perform(get("/public/events/{id}", id)).andExpect(status().isOk());
        mockMvc.perform(get("/public/events/{id}/layout", id)).andExpect(status().isOk());

        verify(discoveryService).detail(id);
        verify(floorPlanService).view(id, false);
    }

    @Test
    void malformedDateIsABadRequest() throws Exception {
        mockMvc.perform(get("/public/events").param("date", "20/12/2026")).andExpect(status().isBadRequest());
    }

    @Test
    void noFilterListsEverythingFromFirstPage() throws Exception {
        mockMvc.perform(get("/public/events")).andExpect(status().isOk());

        verify(discoveryService).search(null, null, null, 0, 20);
    }
}
