package com.aditya.supporthub;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

// Starts the whole application, so it needs a real PostgreSQL database.
// It runs only when DB_PASSWORD and JWT_SECRET are set (GitHub Actions sets both).
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "DB_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "JWT_SECRET", matches = ".+")
class SupportHubApplicationTests {

	@Test
	void contextLoads() {
	}

}