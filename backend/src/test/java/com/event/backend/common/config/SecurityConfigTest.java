package com.event.backend.common.config;

import com.event.backend.modules.auth.controller.AuthController;
import com.event.backend.modules.auth.dto.AccountResponse;
import com.event.backend.modules.auth.service.AuthService;
import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// path ที่ไม่มี controller ตอบ 404 เมื่อผ่านชั้น security แล้ว
@SpringJUnitWebConfig(SecurityConfigTest.TestContext.class)
class SecurityConfigTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, AuthController.class})
    static class TestContext {

        @Bean
        JwtService jwtService() {
            return new JwtService("test-secret-key-that-is-at-least-32-bytes", 60_000);
        }

        @Bean
        UserAccountRepository userAccountRepository() {
            return mock(UserAccountRepository.class);
        }

        @Bean
        com.event.backend.modules.auth.service.LoginAttemptLimiter loginAttemptLimiter() {
            return new com.event.backend.modules.auth.service.LoginAttemptLimiter();
        }

        @Bean
        AuthService authService() {
            return mock(AuthService.class);
        }
    }

    private final JwtService jwtService;
    private final UserAccountRepository userAccountRepository;
    private final AuthService authService;
    private final MockMvc mockMvc;

    SecurityConfigTest(@Autowired WebApplicationContext context, @Autowired JwtService jwtService,
                       @Autowired UserAccountRepository userAccountRepository,
                       @Autowired AuthService authService) {
        this.jwtService = jwtService;
        this.userAccountRepository = userAccountRepository;
        this.authService = authService;
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @Test
    void visitorReachesPublicPathWithoutToken() throws Exception {
        mockMvc.perform(get("/public/event")).andExpect(status().isNotFound());
    }

    @Test
    void registerIsOpenWithoutToken() throws Exception {
        mockMvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"role":"ORGANIZER","email":"org@example.com","password":"password123","displayName":"Somchai","phone":"0800000000"}
                        """))
                .andExpect(status().isCreated());
    }

    @Test
    void meRequiresToken() throws Exception {
        mockMvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsAccountOfTokenOwner() throws Exception {
        UserAccount account = givenAccount(UserAccount.Role.VENDOR);
        when(authService.findAccount(account.getId())).thenReturn(new AccountResponse(
                account.getId(), "shop@example.com", "Somchai",
                UserAccount.Role.VENDOR, UserAccount.Status.ACTIVE, null, null, null, null));

        mockMvc.perform(get("/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(account)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("shop@example.com"));
    }

    @Test
    void vendorIsForbiddenFromAdminPath() throws Exception {
        UserAccount account = givenAccount(UserAccount.Role.VENDOR);

        mockMvc.perform(get("/admin/audit-log").header(HttpHeaders.AUTHORIZATION, bearer(account)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminPassesAdminPath() throws Exception {
        UserAccount account = givenAccount(UserAccount.Role.ADMIN);

        mockMvc.perform(get("/admin/audit-log").header(HttpHeaders.AUTHORIZATION, bearer(account)))
                .andExpect(status().isNotFound());
    }

    private String bearer(UserAccount account) {
        return "Bearer " + jwtService.issue(account);
    }

    private UserAccount givenAccount(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setRole(role);
        when(userAccountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        return account;
    }
}
