package com.event.backend.modules.organizer.controller;

import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.event.service.EventImageService;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.organizer.service.FileUploadService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerTest {

    private final FileUploadService fileUploadService = mock(FileUploadService.class);
    private final EventImageService eventImageService = mock(EventImageService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new FileController(fileUploadService, eventImageService,
                    org.mockito.Mockito.mock(com.event.backend.modules.user.service.ShopImageService.class)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void uploadPassesTheSignedInUserAndFile() throws Exception {
        when(fileUploadService.upload(eq(userId), any())).thenReturn(new FileUploadResponse("organizer/a/1.pdf"));

        mockMvc.perform(multipart("/files").file(new MockMultipartFile("file", new byte[]{1})))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileKey").value("organizer/a/1.pdf"));
    }

    @Test
    void eventImagePurposeGoesToTheImageService() throws Exception {
        when(eventImageService.upload(eq(userId), any())).thenReturn("event/a/1.png");

        mockMvc.perform(multipart("/files").file(new MockMultipartFile("file", new byte[]{1}))
                        .param("purpose", "EVENT_IMAGE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileKey").value("event/a/1.png"));
        verifyNoInteractions(fileUploadService);
    }

    @Test
    void uploadRejectsUnknownPurpose() throws Exception {
        mockMvc.perform(multipart("/files").file(new MockMultipartFile("file", new byte[]{1}))
                        .param("purpose", "OTHER"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(fileUploadService, eventImageService);
    }

    @Test
    void uploadRejectsRequestWithoutFilePart() throws Exception {
        mockMvc.perform(multipart("/files"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(fileUploadService);
    }
}
