package dev.rollstack;

import org.springframework.boot.SpringApplication;

/** Runs the app against a throwaway PostgreSQL: {@code ./mvnw spring-boot:test-run}. */
public class TestRollStackApplication {

    public static void main(String[] args) {
        SpringApplication.from(RollStackApplication::main).with(TestcontainersConfiguration.class).run(args);
    }
}
