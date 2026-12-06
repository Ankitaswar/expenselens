package com.expenselens;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Smoke test: the whole app starts, Flyway migrates, and Hibernate's schema check passes. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ExpenseLensApplicationTests {

    @Test
    void contextLoads() {
    }
}
