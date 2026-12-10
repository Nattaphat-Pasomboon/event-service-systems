package com.event.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.ZoneId;
import java.util.Locale;
import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
@EnableAsync
public class BackendApplication {

	public static final ZoneId TIME_ZONE = ZoneId.of("Asia/Bangkok");

	// เครื่องที่ตั้ง regional format เป็นไทยจะใช้ปฏิทินพุทธ ไดรเวอร์ MySQL จึงเขียนปีเป็น 2569 และอ่านปี 2026 กลับมาเป็น 1483
	// ใส่ใน static block (ไม่ใช่ main) เพื่อให้ทุกทางที่โหลดคลาสนี้ รวมถึงเทสต์ที่โหลด context ใช้ locale เดียวกัน
	static {
		Locale.setDefault(Locale.US);
	}

	public static void main(String[] args) {
		// ต้องตรงกับ jdbc.time_zone ใน application.yml ไม่อย่างนั้น Hibernate จะแปลง LocalDateTime ตอนบันทึก
		TimeZone.setDefault(TimeZone.getTimeZone(TIME_ZONE));
		SpringApplication.run(BackendApplication.class, args);
	}

}
