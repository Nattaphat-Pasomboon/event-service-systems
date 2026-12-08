package com.event.backend.common.config;

import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthFilterTest {

    private final JwtService jwtService = new JwtService("test-secret-key-that-is-at-least-32-bytes", 60_000);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final JwtAuthFilter filter = new JwtAuthFilter(jwtService, userAccountRepository);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatesActiveAccountWithItsRole() throws Exception {
        UserAccount account = givenAccount(UserAccount.Status.ACTIVE);

        Authentication authentication = filterWith(jwtService.issue(account));

        assertThat(authentication.getPrincipal()).isEqualTo(account.getId());
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN");
    }

    @Test
    void suspendedAccountStaysSignedInWithoutAnyRole() throws Exception {
        for (UserAccount.Status status : new UserAccount.Status[]{
                UserAccount.Status.SUSPENDED, UserAccount.Status.BANNED}) {
            UserAccount account = givenAccount(status);

            Authentication authentication = filterWith(jwtService.issue(account));

            assertThat(authentication.getPrincipal()).isEqualTo(account.getId());
            assertThat(authentication.getAuthorities()).isEmpty();
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void organizerGetsRoleOnlyAfterApproval() throws Exception {
        UserAccount organizer = givenAccount(UserAccount.Status.ACTIVE);
        organizer.setRole(UserAccount.Role.ORGANIZER);

        for (UserAccount.OrganizerStatus status : new UserAccount.OrganizerStatus[]{
                UserAccount.OrganizerStatus.PENDING, UserAccount.OrganizerStatus.REJECTED, null}) {
            organizer.setOrganizerStatus(status);
            Authentication authentication = filterWith(jwtService.issue(organizer));
            // ยังล็อกอินได้ (มี principal) แต่ไม่มีสิทธิ์ ROLE_ORGANIZER
            assertThat(authentication.getPrincipal()).isEqualTo(organizer.getId());
            assertThat(authentication.getAuthorities()).isEmpty();
            SecurityContextHolder.clearContext();
        }

        organizer.setOrganizerStatus(UserAccount.OrganizerStatus.APPROVED);
        assertThat(filterWith(jwtService.issue(organizer)).getAuthorities())
                .extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_ORGANIZER");
    }

    @Test
    void ignoresMalformedToken() throws Exception {
        assertThat(filterWith("not-a-token")).isNull();
    }

    private Authentication filterWith(String token) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private UserAccount givenAccount(UserAccount.Status status) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setRole(UserAccount.Role.ADMIN);
        account.setStatus(status);
        when(userAccountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        return account;
    }
}
