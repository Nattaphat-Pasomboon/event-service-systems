package com.event.backend.common.config;

import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

// ไม่เป็น @Component เพราะ Spring Boot จะลงทะเบียนซ้ำเป็น servlet filter
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserAccountRepository userAccountRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(PREFIX)) {
            try {
                // อ่านบัญชีจากฐานข้อมูลทุกครั้ง เพื่อให้การระงับมีผลก่อน token หมดอายุ
                userAccountRepository.findById(jwtService.readUserId(header.substring(PREFIX.length())))
                        .filter(account -> account.getStatus() != UserAccount.Status.BANNED)
                        .ifPresent(account -> SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(account.getId(), null,
                                        List.of(new SimpleGrantedAuthority("ROLE_" + account.getRole().name())))));
            } catch (JwtException | IllegalArgumentException invalidToken) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
