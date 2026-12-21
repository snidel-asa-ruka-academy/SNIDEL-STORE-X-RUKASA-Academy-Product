package com.snidel.store.shared.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;

class StaffJwtPropertiesValidationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(StaffJwtTestConfig.class);

    @Configuration
    @EnableConfigurationProperties(StaffJwtProperties.class)
    static class StaffJwtTestConfig {
        @Bean
        static LocalValidatorFactoryBean validator() {
            return new LocalValidatorFactoryBean();
        }
    }

    @Test
    void startsWhenSecretIsAtLeast32Chars() {
        runner.withPropertyValues(
                        "app.staff-jwt.secret=snidel-staff-dev-secret-key-change-in-prod-32bytes!",
                        "app.staff-jwt.expiration-hours=12")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    StaffJwtProperties props = context.getBean(StaffJwtProperties.class);
                    assertThat(props.secret()).isEqualTo("snidel-staff-dev-secret-key-change-in-prod-32bytes!");
                    assertThat(props.expirationHours()).isEqualTo(12);
                });
    }

    @Test
    void defaultsExpirationHoursTo12WhenNonPositive() {
        runner.withPropertyValues(
                        "app.staff-jwt.secret=snidel-staff-dev-secret-key-change-in-prod-32bytes!",
                        "app.staff-jwt.expiration-hours=0")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(StaffJwtProperties.class).expirationHours()).isEqualTo(12);
                });
    }

    @Test
    void failsFastWhenSecretIsBlank() {
        runner.withPropertyValues(
                        "app.staff-jwt.secret=",
                        "app.staff-jwt.expiration-hours=12")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(fullMessage(context.getStartupFailure())).contains("secret");
                });
    }

    @Test
    void failsFastWhenSecretShorterThan32Chars() {
        runner.withPropertyValues(
                        "app.staff-jwt.secret=too-short-secret",
                        "app.staff-jwt.expiration-hours=12")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(fullMessage(context.getStartupFailure())).contains("secret");
                });
    }

    @Test
    void failsFastWhenSecretMissing() {
        runner.withPropertyValues("app.staff-jwt.expiration-hours=12")
                .run(context -> assertThat(context).hasFailed());
    }

    private static String fullMessage(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Throwable current = ex;
        while (current != null) {
            sb.append(current.getMessage()).append(" | ");
            current = current.getCause();
        }
        return sb.toString();
    }
}
