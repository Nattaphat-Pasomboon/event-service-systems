package com.event.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"app.jwt.secret=test-secret-key-that-is-at-least-32-bytes",
        "app.file-encryption.key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
