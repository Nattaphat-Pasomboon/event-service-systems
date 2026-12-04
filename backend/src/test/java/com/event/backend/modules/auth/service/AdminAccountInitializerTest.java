package com.event.backend.modules.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.mockito.Mockito.*;

class AdminAccountInitializerTest {

    private final AuthService authService = mock(AuthService.class);

    @Test
    void createsAdminWhenBothValuesAreSet() {
        new AdminAccountInitializer(authService, "root@example.com", "password123")
                .run(new DefaultApplicationArguments());

        verify(authService).createAdminIfAbsent("root@example.com", "password123");
    }

    @Test
    void skipsWhenPasswordIsBlank() {
        new AdminAccountInitializer(authService, "root@example.com", " ")
                .run(new DefaultApplicationArguments());

        verifyNoInteractions(authService);
    }
}
