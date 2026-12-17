package com.event.backend.common.config;

import com.event.backend.modules.auth.service.JwtService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService,
                                           UserAccountRepository userAccountRepository,
                                           Environment environment) throws Exception {
        // เอกสาร API เปิดสาธารณะเฉพาะ profile dev นอกนั้นเฉพาะ Admin
        boolean docsPublic = environment.acceptsProfiles(Profiles.of("dev"));
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> docs(auth, docsPublic)
                        .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login").permitAll()
                        .requestMatchers("/public/**", "/api/health", "/actuator/health", "/error").permitAll()
                        // ผู้เยี่ยมชมค้นหาและดู Event ที่เปิดรับจองได้ เฉพาะ GET สามเส้นนี้
                        .requestMatchers(HttpMethod.GET, "/events", "/events/*", "/events/*/floor-plan").permitAll()
                        // ผู้ที่ถูกระงับหรือยังไม่ได้รับอนุมัติไม่มี role จึงเข้าแดชบอร์ดไม่ได้ ห้ามพึ่ง authenticated()
                        .requestMatchers("/dashboard").hasAnyRole(UserAccount.Role.ADMIN.name(),
                                UserAccount.Role.ORGANIZER.name(), UserAccount.Role.VENDOR.name())
                        .requestMatchers("/admin/**").hasRole(UserAccount.Role.ADMIN.name())
                        // ผู้จัดงานที่ถูกระงับ Admin ดูแลแทนได้ที่รายการสลิปรายงาน (ต้องระบุ eventId service ตรวจสิทธิ์ดูแลแทน)
                        .requestMatchers(HttpMethod.GET, "/organizer/payments")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers("/organizer/**").hasRole(UserAccount.Role.ORGANIZER.name())
                        .requestMatchers(HttpMethod.PATCH, "/events/*/approval").hasRole(UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/events/*/submit").hasRole(UserAccount.Role.ORGANIZER.name())
                        .requestMatchers(HttpMethod.POST, "/events").hasRole(UserAccount.Role.ORGANIZER.name())
                        .requestMatchers(HttpMethod.PATCH, "/events/*").hasRole(UserAccount.Role.ORGANIZER.name())
                        .requestMatchers("/events/*/zones", "/events/*/zones/**", "/events/*/booths",
                                "/events/*/booths/**", "/events/*/layout").hasRole(UserAccount.Role.ORGANIZER.name())
                        .requestMatchers(HttpMethod.POST, "/events/*/publish").hasRole(UserAccount.Role.ORGANIZER.name())
                        // POST คือผู้ค้าเลือกบูธ method อื่นคือผู้จัดงานดูรายการจอง ต้องเรียงตามนี้
                        .requestMatchers(HttpMethod.POST, "/events/*/bookings").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers("/events/*/bookings")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers("/events/*/bookings/hold").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.POST, "/bookings/*/submit").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.DELETE, "/bookings/*/hold").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.POST, "/bookings/*/checkin-token").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.POST, "/bookings/*/cancel").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.GET, "/bookings/*/cancellation").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.PATCH, "/bookings/*")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/bookings/*/allocate")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/events/*/checkin")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers("/events/*/attendance", "/events/*/attendance/*")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/events/*/cancel")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/events/*/close", "/events/*/complete")
                        .hasRole(UserAccount.Role.ORGANIZER.name())
                        // ผู้จัดงานที่ถูกระงับไม่มี role แต่ยังต้องบันทึกคืนเงินได้ service ตรวจว่าเป็นเจ้าของรายการ
                        .requestMatchers(HttpMethod.POST, "/refunds/*/complete").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/refunds/*").authenticated()
                        .requestMatchers(HttpMethod.POST, "/refunds/*/complaint").hasRole(UserAccount.Role.VENDOR.name())
                        // สลิปคืนเงินเปิดได้ทั้งผู้จัดงานและผู้ค้าที่ได้รับคืน service ตรวจว่าเป็นเจ้าของ
                        .requestMatchers("/refunds/*/slip").authenticated()
                        .requestMatchers("/vendor/**").hasRole(UserAccount.Role.VENDOR.name())
                        // ห้ามระบุ method เพราะ HEAD จะหลุดไปถึง handler ของ GET
                        .requestMatchers("/reports/revenue")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/invoices")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        .requestMatchers(HttpMethod.POST, "/invoices/*/payments").hasRole(UserAccount.Role.VENDOR.name())
                        .requestMatchers(HttpMethod.PATCH, "/payments/*/verify")
                        .hasAnyRole(UserAccount.Role.ORGANIZER.name(), UserAccount.Role.ADMIN.name())
                        // สลิปเปิดได้ทั้งผู้จัดงานเจ้าของงานและผู้ค้าที่ส่ง service ตรวจว่าเป็นเจ้าของ
                        .requestMatchers(HttpMethod.GET, "/payments/*/slip").authenticated()
                        .requestMatchers(HttpMethod.POST, "/users/*/suspend", "/users/*/reactivate")
                        .hasRole(UserAccount.Role.ADMIN.name())
                        // POST /appeals เว้นไว้ให้ผู้ถูกระงับยื่นอุทธรณ์ method อื่นต้องเป็น Admin
                        // ห้ามระบุแค่ GET เพราะ HEAD จะหลุดไปถึง handler ของ GET
                        .requestMatchers(HttpMethod.POST, "/appeals").authenticated()
                        .requestMatchers("/appeals", "/appeals/**").hasRole(UserAccount.Role.ADMIN.name())
                        // ผู้จัดงานที่ถูกระงับ (ESCALATED) ยังต้องส่งสลิปคืนเงินได้ service ตรวจว่าเป็นเจ้าของเคส
                        .requestMatchers(HttpMethod.POST, "/disputes/*/refund-slip").authenticated()
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtAuthFilter(jwtService, userAccountRepository),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static final String[] DOCS = {"/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"};

    private static AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry docs(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry registry,
            boolean pub) {
        return pub ? registry.requestMatchers(DOCS).permitAll()
                : registry.requestMatchers(DOCS).hasRole(UserAccount.Role.ADMIN.name());
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // ปิดผู้ใช้ "user" ที่ Spring Boot สร้างให้เองเมื่อไม่มี bean นี้
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }
}
