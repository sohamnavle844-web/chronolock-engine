package com.chronolock.engine;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@Disabled("Requires a running MySQL database and environment secrets (CHRONOLOCK_DB_PASSWORD, CHRONOLOCK_CRYPTO_SECRET_KEY, CHRONOLOCK_JWT_SECRET).")
class EngineApplicationTests {

	@Test
	void contextLoads() {
	}

}
