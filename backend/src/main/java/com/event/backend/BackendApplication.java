package com.event.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class BackendApplication {

	public static void main(String[] args) {
		// LocalDateTime ในระบบเป็น UTC ถ้า JVM ใช้เขตเวลาอื่น Hibernate (jdbc.time_zone=UTC) จะแปลงซ้ำตอนบันทึก
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(BackendApplication.class, args);
	}

}
