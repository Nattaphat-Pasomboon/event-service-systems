package com.event.backend.modules.auth.controller;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.exception.GlobalExceptionHandler;
import com.event.backend.modules.auth.dto.AccountResponse;
import com.event.backend.modules.auth.dto.LoginRequest;
import com.event.backend.modules.auth.dto.RegisterRequest;
import com.event.backend.modules.auth.dto.TokenResponse;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private final AuthService authService = mock(AuthService.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new AuthController(authService, new com.event.backend.modules.auth.service.LoginAttemptLimiter()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    private final TokenResponse token = new TokenResponse("jwt", new AccountResponse(
            UUID.randomUUID(), "org@example.com", "Somchai",
            UserAccount.Role.ORGANIZER, UserAccount.Status.ACTIVE, UserAccount.OrganizerStatus.PENDING, null, null, null));

    @Test
    void registerReturnsCreatedWithToken() throws Exception {
        when(authService.register(new RegisterRequest(RegisterRequest.Role.ORGANIZER,
                "org@example.com", "password123", "Somchai", "0800000000", null))).thenReturn(token);

        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ORGANIZER","email":"org@example.com","password":"password123","displayName":"Somchai","phone":"0800000000"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").value("jwt"))
                .andExpect(jsonPath("$.timestamp").value(endsWith("+07:00")))
                .andExpect(jsonPath("$.data.account.role").value("ORGANIZER"))
                .andExpect(jsonPath("$.data.account.passwordHash").doesNotExist());
    }

    @Test
    void registerRejectsShortPasswordAndMissingRole() throws Exception {
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"shop@example.com","password":"short","displayName":"Somchai","phone":"0800000000"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(allOf(containsString("password"), containsString("role"))));
        verifyNoInteractions(authService);
    }

    @Test
    void registerRejectsAdminRole() throws Exception {
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ADMIN","email":"root@example.com","password":"password123","displayName":"Somchai","phone":"0800000000"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("อ่านข้อมูลที่ส่งมาไม่ได้ ตรวจรูปแบบ JSON และค่าของแต่ละ field"));
        verifyNoInteractions(authService);
    }

    @Test
    void sixWrongPasswordsInARowAreRefusedWithTooManyRequestsEvenForTheRightPassword() throws Exception {
        when(authService.login(new LoginRequest("shop@example.com", "wrong-password")))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง"));
        String wrong = """
                {"email":"Shop@Example.com","password":"wrong-password"}
                """;
        when(authService.login(new LoginRequest("Shop@Example.com", "wrong-password")))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง"));

        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(status().isTooManyRequests());
        // กำลังถูกจำกัดอยู่ รหัสผ่านที่ถูกก็ยังเข้าไม่ได้จนกว่าหน้าต่างจะหมด
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"shop@example.com","password":"password123"}
                        """))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void emailVariantsThatTheServiceTreatsAsOneAccountShareOneLimit() throws Exception {
        when(authService.login(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง"));
        // อักขระควบคุมนำหน้า trim ตัดออก service จึงมองเป็นบัญชีเดียวกัน
        String[] variants = {"shop@example.com", "\\u0001shop@example.com", "\\u0002SHOP@example.com",
                " shop@example.com", "\\u0003shop@example.com"};
        for (String email : variants) {
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"wrong-password\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\\u0004shop@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void aSuccessfulLoginClearsTheFailureCountOfThatEmail() throws Exception {
        when(authService.login(new LoginRequest("shop@example.com", "wrong-password")))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง"));
        when(authService.login(new LoginRequest("shop@example.com", "password123"))).thenReturn(token);
        String wrong = """
                {"email":"shop@example.com","password":"wrong-password"}
                """;
        String right = """
                {"email":"shop@example.com","password":"password123"}
                """;

        for (int round = 0; round < 3; round++) {
            for (int attempt = 0; attempt < 4; attempt++) {
                mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                        .andExpect(status().isUnauthorized());
            }
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(right))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void loginMapsBusinessErrorToItsStatus() throws Exception {
        when(authService.login(new LoginRequest("shop@example.com", "wrong-password")))
                .thenThrow(new BusinessException(HttpStatus.UNAUTHORIZED, "อีเมลหรือรหัสผ่านไม่ถูกต้อง"));

        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"shop@example.com","password":"wrong-password"}
                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }
}
