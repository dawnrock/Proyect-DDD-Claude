package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Un despliegue público (perfil {@code prod}) no arranca con la contraseña de demostración del README (#242, W16 del
 * modelo de amenazas): con ella cualquiera entraría como administrador, o lo vincularía a su cuenta de Auth0.
 */
class DemoPasswordCheckTests {

    /** El hash de {@code application-demo.properties}: el de la contraseña {@code demo}. */
    private static final String DEMO_HASH = "$2a$10$XbpS91y/CFr.Zvx6Xxi7RuLFFUMRM9adecz2G7FO4YClrsKKCdKWW";
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Support.class, DemoPasswordCheck.class);

    /** Sin {@code @Configuration} a propósito: el escaneo de los tests de contexto completo no debe recogerla. */
    @EnableConfigurationProperties(SecurityUsersProperties.class)
    static class Support {

        @Bean
        PasswordEncoder passwordEncoder() {
            return ENCODER;
        }
    }

    private static String[] users(String adminHash, String adaHash) {
        return new String[] {"app.security.users[0].username=admin", "app.security.users[0].password-hash=" + adminHash,
                "app.security.users[0].role=ADMIN", "app.security.users[1].username=ada",
                "app.security.users[1].password-hash=" + adaHash, "app.security.users[1].role=USER"};
    }

    @Test
    @DisplayName("Con prod y un usuario con el hash de demo no arranca, y nombra al usuario y las variables")
    void withProdAndTheDemoHashTheApplicationDoesNotStart() {
        String ownHash = ENCODER.encode("una-contraseña-propia");
        runner.withPropertyValues("spring.profiles.active=prod").withPropertyValues(users(DEMO_HASH, ownHash))
                .run(context -> assertThat(context).getFailure()
                        .hasStackTraceContaining("contraseña de demostración")
                        .hasStackTraceContaining("[admin]")
                        .hasStackTraceContaining("APP_SECURITY_USERS_"));
    }

    @Test
    @DisplayName("Con prod, un hash de demo recién generado (otra sal) también lo detecta")
    void withProdAFreshDemoHashIsDetectedToo() {
        runner.withPropertyValues("spring.profiles.active=prod")
                .withPropertyValues(users(ENCODER.encode("una-contraseña-propia"), ENCODER.encode("demo")))
                .run(context -> assertThat(context).getFailure().hasStackTraceContaining("[ada]"));
    }

    @Test
    @DisplayName("Con prod y APP_ADMIN_PASSWORD=demo no arranca")
    void withProdAndTheAdminVariableSetToDemoTheApplicationDoesNotStart() {
        runner.withPropertyValues("spring.profiles.active=prod", "APP_ADMIN_USERNAME=jefa", "APP_ADMIN_PASSWORD=demo")
                .run(context -> assertThat(context).getFailure().hasStackTraceContaining("[jefa]"));
    }

    @Test
    @DisplayName("Con prod y APP_ADMIN_PASSWORD=demo sin nombre de usuario, el mensaje nombra la variable")
    void withProdAndTheAdminPasswordWithoutUsernameTheMessageNamesTheVariable() {
        runner.withPropertyValues("spring.profiles.active=prod", "APP_ADMIN_PASSWORD=demo")
                .run(context -> assertThat(context).getFailure().hasStackTraceContaining("[APP_ADMIN_PASSWORD]"));
    }

    @Test
    @DisplayName("Con prod y contraseñas propias arranca")
    void withProdAndOwnPasswordsTheApplicationStarts() {
        runner.withPropertyValues("spring.profiles.active=prod", "APP_ADMIN_USERNAME=jefa",
                        "APP_ADMIN_PASSWORD=otra-contraseña-propia")
                .withPropertyValues(users(ENCODER.encode("una-contraseña-propia"), ENCODER.encode("otra-más")))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("Sin prod arranca aunque los usuarios tengan la contraseña de demo: es la práctica en local")
    void withoutProdTheDemoUsersStart() {
        runner.withPropertyValues("spring.profiles.active=demo", "APP_ADMIN_USERNAME=jefa", "APP_ADMIN_PASSWORD=demo")
                .withPropertyValues(users(DEMO_HASH, DEMO_HASH))
                .run(context -> assertThat(context).hasNotFailed());
    }
}
