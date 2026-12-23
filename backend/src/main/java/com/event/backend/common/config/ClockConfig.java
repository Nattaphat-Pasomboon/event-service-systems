package com.event.backend.common.config;

import com.event.backend.BackendApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** เวลา "ตอนนี้" ของกติกาธุรกิจมาจาก bean นี้ เพื่อให้เทสต์ตรึงเวลาได้ */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(BackendApplication.TIME_ZONE);
    }
}
