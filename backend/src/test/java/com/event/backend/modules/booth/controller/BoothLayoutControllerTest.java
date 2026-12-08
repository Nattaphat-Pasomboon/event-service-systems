package com.event.backend.modules.booth.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.booth.dto.BoothCreate;
import com.event.backend.modules.booth.dto.BoothUpdate;
import com.event.backend.modules.booth.dto.LayoutSave;
import com.event.backend.modules.booth.dto.ZoneCreate;
import com.event.backend.modules.booth.dto.ZoneUpdate;
import com.event.backend.modules.booth.service.EventBoothService;
import com.event.backend.modules.booth.service.EventLayoutService;
import com.event.backend.modules.booth.service.EventZoneService;
import com.event.backend.modules.event.entity.EventBooth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BoothLayoutControllerTest {

    private final EventZoneService zoneService = mock(EventZoneService.class);
    private final EventBoothService boothService = mock(EventBoothService.class);
    private final EventLayoutService layoutService = mock(EventLayoutService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new BoothLayoutController(zoneService, boothService, layoutService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();
    private final UUID itemId = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(organizerId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void zoneEndpointPassesOrganizerEventAndForm() throws Exception {
        ok(get("/events/{id}/zones", eventId));
        ok(json(post("/events/{id}/zones", eventId), "{\"name\":\"A\",\"price\":500}"));
        ok(json(patch("/events/{id}/zones/{zone}", eventId, itemId), "{\"price\":700}"));
        ok(delete("/events/{id}/zones/{zone}", eventId, itemId));

        verify(zoneService).list(organizerId, eventId);
        verify(zoneService).create(organizerId, eventId, new ZoneCreate("A", new BigDecimal("500")));
        verify(zoneService).update(organizerId, eventId, itemId, new ZoneUpdate(null, new BigDecimal("700")));
        verify(zoneService).delete(organizerId, eventId, itemId);
    }

    @Test
    void boothEndpointPassesOrganizerEventAndForm() throws Exception {
        ok(get("/events/{id}/booths", eventId));
        ok(json(post("/events/{id}/booths", eventId),
                "{\"code\":\"A01\",\"zoneId\":\"" + itemId + "\",\"widthM\":3,\"depthM\":2}"));
        ok(json(patch("/events/{id}/booths/{booth}", eventId, itemId), "{\"status\":\"DISABLED\"}"));
        ok(delete("/events/{id}/booths/{booth}", eventId, itemId));

        verify(boothService).list(organizerId, eventId);
        verify(boothService).create(organizerId, eventId, new BoothCreate("A01", itemId, new BigDecimal("3"),
                new BigDecimal("2"), null, null, null));
        verify(boothService).update(organizerId, eventId, itemId,
                new BoothUpdate(null, null, null, null, null, null, EventBooth.Status.DISABLED));
        verify(boothService).delete(organizerId, eventId, itemId);
    }

    @Test
    void layoutAndPublishPassThrough() throws Exception {
        ok(json(put("/events/{id}/layout", eventId),
                "{\"boothList\":[{\"boothId\":\"" + itemId + "\",\"posX\":1,\"posY\":2}]}"));
        ok(post("/events/{id}/publish", eventId));

        verify(layoutService).save(organizerId, eventId,
                new LayoutSave(List.of(new LayoutSave.Position(itemId, 1, 2))));
        verify(layoutService).publish(organizerId, eventId);
    }

    @Test
    void zoneFormIsValidated() throws Exception {
        String longName = "ก".repeat(51);
        rejected(json(post("/events/{id}/zones", eventId), "{\"price\":1}"), "name");
        rejected(json(post("/events/{id}/zones", eventId), "{\"name\":\"A\"}"), "price");
        for (String price : List.of("0", "1.001", "100000000")) {
            rejected(json(post("/events/{id}/zones", eventId),
                    "{\"name\":\"A\",\"price\":" + price + "}"), "price");
            rejected(json(patch("/events/{id}/zones/{zone}", eventId, itemId),
                    "{\"price\":" + price + "}"), "price");
        }
        rejected(json(post("/events/{id}/zones", eventId),
                "{\"name\":\"" + longName + "\",\"price\":1}"), "name");
        rejected(json(patch("/events/{id}/zones/{zone}", eventId, itemId), "{\"name\":\" \"}"), "name");
        rejected(json(patch("/events/{id}/zones/{zone}", eventId, itemId),
                "{\"name\":\"" + longName + "\"}"), "name");
        verifyNoInteractions(zoneService);
    }

    @Test
    void boothFormIsValidated() throws Exception {
        String valid = "\"code\":\"A01\",\"zoneId\":\"" + itemId + "\",\"widthM\":3,\"depthM\":2";
        for (String field : List.of("code", "zoneId", "widthM", "depthM")) {
            rejected(json(post("/events/{id}/booths", eventId),
                    "{" + valid.replace("\"" + field + "\"", "\"ignored\"") + "}"), field);
        }
        for (String wrong : List.of("\"code\":\"12345678901\"", "\"widthM\":0", "\"widthM\":1000",
                "\"depthM\":0", "\"depthM\":1.001", "\"posX\":-1", "\"posX\":100001",
                "\"posY\":-1", "\"posY\":100001")) {
            String field = wrong.substring(1, wrong.indexOf('"', 1));
            rejected(json(post("/events/{id}/booths", eventId), "{" + valid + "," + wrong + "}"), field);
            rejected(json(patch("/events/{id}/booths/{booth}", eventId, itemId), "{" + wrong + "}"), field);
        }
        rejected(json(patch("/events/{id}/booths/{booth}", eventId, itemId), "{\"code\":\" \"}"), "code");
        verifyNoInteractions(boothService);
    }

    @Test
    void layoutFormIsValidated() throws Exception {
        String tooMany = IntStream.range(0, 501)
                .mapToObj(index -> "{\"boothId\":\"" + itemId + "\"}")
                .collect(Collectors.joining(","));
        for (String body : List.of("{}", "{\"boothList\":[null]}", "{\"boothList\":[{}]}",
                "{\"boothList\":[{\"boothId\":\"" + itemId + "\",\"posX\":-1,\"posY\":0}]}",
                "{\"boothList\":[{\"boothId\":\"" + itemId + "\",\"posX\":0,\"posY\":100001}]}",
                "{\"boothList\":[" + tooMany + "]}")) {
            rejected(json(put("/events/{id}/layout", eventId), body), "boothList");
        }
        verifyNoInteractions(layoutService);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private void ok(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isOk());
    }

    private void rejected(MockHttpServletRequestBuilder request, String field) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString(field)));
    }
}
