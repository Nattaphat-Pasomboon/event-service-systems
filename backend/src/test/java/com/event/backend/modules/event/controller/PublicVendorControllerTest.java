package com.event.backend.modules.event.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.service.PublicVendorSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PublicVendorControllerTest {

    private final PublicVendorSearchService service = mock(PublicVendorSearchService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PublicVendorController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void passesKeywordAndEventToTheService() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(get("/public/events/{id}/vendors", id).param("q", "กาแฟ")).andExpect(status().isOk());
        mockMvc.perform(get("/public/events/{id}/vendors", id)).andExpect(status().isOk());

        verify(service).search(id, "กาแฟ");
        verify(service).search(id, null);
    }
}
