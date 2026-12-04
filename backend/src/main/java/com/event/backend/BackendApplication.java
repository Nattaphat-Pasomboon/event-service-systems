package com.event.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.time.ZoneId;
import java.util.TimeZone;

@SpringBootApplication
public class BackendApplication {

	public static final ZoneId TIME_ZONE = ZoneId.of("Asia/Bangkok");

	public static void main(String[] args) {
		// ต้องตรงกับ jdbc.time_zone ใน application.yml ไม่อย่างนั้น Hibernate จะแปลง LocalDateTime ตอนบันทึก
		TimeZone.setDefault(TimeZone.getTimeZone(TIME_ZONE));
		SpringApplication.run(BackendApplication.class, args);
	}

}
