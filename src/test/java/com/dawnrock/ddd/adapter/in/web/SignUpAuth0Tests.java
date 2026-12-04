package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.dawnrock.ddd.adapter.in.CustomerRegistration;
import com.dawnrock.ddd.adapter.in.IdentityAlreadyLinkedException;
import com.dawnrock.ddd.adapter.in.PendingIdentityExpiredException;
import com.dawnrock.ddd.adapter.in.TooManySignUpsException;
import com.dawnrock.ddd.adapter.in.UsernameTakenException;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.domain.model.DuplicateCustomerException;
import com.dawnrock.ddd.domain.model.InsufficientInitialDepositException;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.TaxId;
import com.dawnrock.ddd.adapter.in.PendingIdentity;
import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.SignUpLimit;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.adapter.in.UnverifiedEmailException;

/**
 * Alta de cliente con una identidad de Auth0, sin contraseña local (#198, ADR 0024): el asistente de tres pasos en modo
 * Auth0. {@link CustomerRegistration} es un doble: el contrato fija su API, no su cuerpo. Contrato:
 * {@code docs/contracts/auth0-sign-up.md}.
 */
@WebMvcTest(SignUpController.class)
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class,
        SignUpAuth0Tests.FixedClock.class})
class SignUpAuth0Tests {

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-11-26T10:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Clock clock;

    @MockitoBean
    private CustomerRegistration registration;

    /** Sin preparar, nunca bloquea (Mockito devuelve un {@code Optional} vacío). */
    @MockitoBean
    private SignUpLimit signUpLimit;

    private MockHttpSession session;

    @BeforeEach
    void aSessionWithAPendingIdentity() {
        session = new MockHttpSession();
        session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE, pendingCreatedMinutesAgo(5, "ada@example.com"));
    }

    private PendingIdentity pendingCreatedMinutesAgo(long minutes, String email) {
        return new PendingIdentity("auth0", "auth0|abc123", email, true, clock.instant().minusSeconds(minutes * 60));
    }

    private static MockHttpServletRequestBuilder post(String url) {
        return MockMvcRequestBuilders.post(url).with(csrf());
    }

    private PendingIdentity pendingInSession() {
        return (PendingIdentity) session.getAttribute(PendingIdentity.SESSION_ATTRIBUTE);
    }

    private SignUpForm formInSession() {
        return (SignUpForm) session.getAttribute(SignUpController.FORM);
    }

    private void startAuth0Wizard() throws Exception {
        mvc.perform(get("/signup").param("auth0", "").session(session)).andExpect(status().isOk());
    }

    private void completeStep1() throws Exception {
        mvc.perform(post("/signup").session(session).param("fullName", "Ada Lovelace").param("taxId", "12345678Z")
                .param("email", "ada@example.com")).andExpect(redirectedUrl("/signup/access"));
    }

    private void completeStep2() throws Exception {
        completeStep1();
        mvc.perform(post("/signup/access").session(session).param("username", "ada"))
                .andExpect(redirectedUrl("/signup/account"));
    }

    @Nested
    @DisplayName("Con el correo sin verificar en Auth0 (#233)")
    class UnverifiedEmail {

        private PendingIdentity unverified() {
            return new PendingIdentity("auth0", "auth0|abc123", "ada@example.com", false,
                    clock.instant().minusSeconds(60));
        }

        @Test
        @DisplayName("En inglés, la página de confirmar el correo sale en inglés (#225)")
        void inEnglishTheConfirmEmailPageComesInEnglish() throws Exception {
            session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE, unverified());

            String html = mvc.perform(get("/signup?auth0").session(session).header("Accept-Language", "en"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("Confirm your email").contains("Auth0 has sent a message to")
                    .doesNotContain("Confirma tu correo");
        }

        @Test
        @DisplayName("GET /signup?auth0 no arranca el asistente: explica que hay que confirmar el correo y volver a entrar")
        void theWizardDoesNotStartAndExplainsHowToConfirmTheEmail() throws Exception {
            session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE, unverified());

            String html = mvc.perform(get("/signup?auth0").session(session))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/verify-email"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("Confirma tu correo").contains("ada@example.com")
                    .containsPattern("<a [^>]*href=\"/oauth2/authorization/auth0\"[^>]*>")
                    .doesNotContain("Paso 1 de 3");
            assertThat(formInSession() == null || !formInSession().isExternalIdentity()).isTrue();
            assertThat(pendingInSession()).isNull();
        }

        @Test
        @DisplayName("Sin correo en Auth0, la página explica que hay que confirmar uno en Auth0")
        void withoutAnEmailThePageAsksToConfirmOneInAuth0() throws Exception {
            session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE,
                    new PendingIdentity("auth0", "auth0|abc123", null, false, clock.instant().minusSeconds(60)));

            String html = mvc.perform(get("/signup?auth0").session(session))
                    .andExpect(view().name("signup/verify-email"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("no tiene un correo confirmado").doesNotContain("null");
        }

        @Test
        @DisplayName("En el paso 1, un correo vacío enviado por el navegador no da error: se usa el de Auth0")
        void anEmptyEmailFromTheBrowserIsNotAnErrorInStep1() throws Exception {
            startAuth0Wizard();

            mvc.perform(post("/signup").session(session).param("fullName", "Ada Lovelace").param("taxId", "12345678Z")
                    .param("email", "")).andExpect(redirectedUrl("/signup/access"));

            assertThat(formInSession().getEmail()).isEqualTo("ada@example.com");
        }

        @Test
        @DisplayName("Si el alta lo rechaza por el correo, enseña la misma página y no queda nada en la sesión")
        void whenTheRegistrationRejectsTheEmailItShowsTheSamePage() throws Exception {
            startAuth0Wizard();
            completeStep2();
            when(registration.registerWithExternalIdentity(any(SignUpCommand.class), any(PendingIdentity.class),
                    any())).thenThrow(new UnverifiedEmailException("auth0"));

            mvc.perform(post("/signup/account").session(session).param("initialDeposit", "100.00")
                            .param("currency", "EUR").param("conditionsAccepted", "true"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/verify-email"));

            assertThat(pendingInSession()).isNull();
        }
    }

    @Nested
    @DisplayName("GET /signup?auth0")
    class Arranque {

        @Test
        @DisplayName("Sin identidad pendiente lleva a /login?link-expired")
        void withoutPendingIdentityItRedirectsToLinkExpired() throws Exception {
            mvc.perform(get("/signup").param("auth0", ""))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login?link-expired"));
        }

        @Test
        @DisplayName("Con la identidad pendiente caducada la quita de la sesión y lleva a /login?link-expired")
        void withAnExpiredPendingIdentityItIsRemovedAndRedirected() throws Exception {
            session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE, pendingCreatedMinutesAgo(11, "ada@example.com"));

            mvc.perform(get("/signup?auth0").session(session))
                    .andExpect(redirectedUrl("/login?link-expired"));

            assertThat(pendingInSession()).isNull();
        }

        @Test
        @DisplayName("Con identidad pendiente enseña el paso 1 con el correo de Auth0 y vuelve a la página de vinculación")
        void withAPendingIdentityItShowsStep1WithTheAuth0Email() throws Exception {
            String html = mvc.perform(get("/signup?auth0").session(session))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/data"))
                    .andExpect(content().string(containsString("Paso 1 de 3")))
                    .andReturn().getResponse().getContentAsString();

            assertThat(FieldTags.tag(html, "email")).contains("value=\"ada@example.com\"");
            assertThat(html).containsPattern("<a [^>]*href=\"/login/link\"[^>]*>");
            assertThat(formInSession().isExternalIdentity()).isTrue();
        }

        @Test
        @DisplayName("El correo es el verificado de Auth0 y no se puede cambiar: el campo es de solo lectura (#233)")
        void theEmailIsAuth0sVerifiedOneAndReadOnly() throws Exception {
            String html = mvc.perform(get("/signup?auth0").session(session))
                    .andReturn().getResponse().getContentAsString();

            assertThat(FieldTags.tag(html, "email")).contains("readonly")
                    .containsPattern("aria-describedby=\"email-help\"");
            assertThat(html).containsPattern("<p [^>]*id=\"email-help\"[^>]*>[^<]*verificado[^<]*</p>");
        }

        @Test
        @DisplayName("Aunque se envíe otro correo en el paso 1, el formulario se queda con el de Auth0 (#233)")
        void postingAnotherEmailKeepsAuth0s() throws Exception {
            startAuth0Wizard();

            mvc.perform(post("/signup").session(session).param("fullName", "Ada Lovelace").param("taxId", "12345678Z")
                    .param("email", "otra@example.com")).andExpect(redirectedUrl("/signup/access"));

            assertThat(formInSession().getEmail()).isEqualTo("ada@example.com");
        }

        @Test
        @DisplayName("Sin correo en la identidad pendiente el campo queda vacío")
        void withoutEmailTheFieldIsEmpty() throws Exception {
            session.setAttribute(PendingIdentity.SESSION_ATTRIBUTE, pendingCreatedMinutesAgo(1, null));

            String html = mvc.perform(get("/signup?auth0").session(session)).andReturn().getResponse()
                    .getContentAsString();

            assertThat(FieldTags.tag(html, "email")).contains("value=\"\"").doesNotContain("null");
        }

        @Test
        @DisplayName("Sustituye cualquier asistente que hubiera en la sesión por un formulario nuevo en modo Auth0")
        void itReplacesAnyWizardInTheSession() throws Exception {
            mvc.perform(get("/signup").session(session)).andExpect(status().isOk());
            completeStep1();
            assertThat(formInSession().isExternalIdentity()).isFalse();
            assertThat(formInSession().isPersonalDataDone()).isTrue();

            mvc.perform(get("/signup?auth0").session(session)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Ada Lovelace"))));

            assertThat(formInSession().isExternalIdentity()).isTrue();
            assertThat(formInSession().isPersonalDataDone()).isFalse();
            assertThat(formInSession().getFullName()).isNull();
        }

        @Test
        @DisplayName("El navegador no puede cambiar de modo enviando externalIdentity")
        void theBrowserCannotSwitchModes() throws Exception {
            mvc.perform(post("/signup").session(session).param("externalIdentity", "true")
                    .param("fullName", "Ada Lovelace").param("taxId", "12345678Z").param("email", "ada@example.com"))
                    .andExpect(redirectedUrl("/signup/access"));

            assertThat(formInSession().isExternalIdentity()).isFalse();
            mvc.perform(get("/signup/access").session(session))
                    .andExpect(content().string(containsString("name=\"password\"")));
        }
    }

    @Nested
    @DisplayName("GET /signup sin auth0")
    class AltaClasica {

        @Test
        @DisplayName("Un formulario Auth0 abandonado, con la identidad pendiente caducada o ausente, se descarta y sale un paso 1 limpio")
        void aLeftoverAuth0FormWithoutPendingIdentityIsDiscarded() throws Exception {
            startAuth0Wizard();
            session.removeAttribute(PendingIdentity.SESSION_ATTRIBUTE);

            String html = mvc.perform(get("/signup").session(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(FieldTags.tag(html, "email")).contains("value=\"\"");
            assertThat(html).containsPattern("<a [^>]*href=\"/login\"[^>]*>");
            assertThat(formInSession().isExternalIdentity()).isFalse();
        }

        @Test
        @DisplayName("Un formulario Auth0 con identidad pendiente vigente se conserva")
        void aLeftoverAuth0FormWithAValidPendingIdentityIsKept() throws Exception {
            startAuth0Wizard();

            mvc.perform(get("/signup").session(session)).andExpect(status().isOk());

            assertThat(formInSession().isExternalIdentity()).isTrue();
        }
    }

    @Nested
    @DisplayName("Paso 1 en modo Auth0")
    class Paso1 {

        @Test
        @DisplayName("Sin identidad pendiente, el envío lleva a /login?link-expired")
        void withoutPendingIdentityThePostRedirects() throws Exception {
            startAuth0Wizard();
            session.removeAttribute(PendingIdentity.SESSION_ATTRIBUTE);

            mvc.perform(post("/signup").session(session).param("fullName", "Ada Lovelace")
                            .param("taxId", "12345678Z").param("email", "ada@example.com"))
                    .andExpect(redirectedUrl("/login?link-expired"));
        }

        @Test
        @DisplayName("Completar el paso 1 renueva la identidad pendiente: la misma identidad con createdAt = ahora")
        void completingTheStepRenewsThePendingIdentity() throws Exception {
            PendingIdentity before = pendingInSession();
            startAuth0Wizard();

            completeStep1();

            assertThat(pendingInSession()).isEqualTo(new PendingIdentity(before.provider(), before.subject(),
                    before.email(), before.emailVerified(), clock.instant()));
        }

        @Test
        @DisplayName("Un paso 1 con errores no renueva la identidad pendiente")
        void aStepWithErrorsDoesNotRenewThePendingIdentity() throws Exception {
            PendingIdentity before = pendingInSession();
            startAuth0Wizard();

            mvc.perform(post("/signup").session(session).param("fullName", "").param("taxId", "x")
                            .param("email", "ada@example.com"))
                    .andExpect(status().isOk());

            assertThat(pendingInSession()).isSameAs(before);
        }
    }

    @Nested
    @DisplayName("Paso 2 en modo Auth0")
    class Paso2 {

        @BeforeEach
        void startedAndStep1Done() throws Exception {
            startAuth0Wizard();
            completeStep1();
        }

        @Test
        @DisplayName("Solo pide el usuario: no pinta campos de contraseña y explica que se entra con Auth0")
        void itAsksOnlyForTheUsername() throws Exception {
            String html = mvc.perform(get("/signup/access").session(session))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/access"))
                    .andExpect(content().string(not(containsString("name=\"password\""))))
                    .andExpect(content().string(not(containsString("name=\"passwordRepetition\""))))
                    .andExpect(content().string(containsString(
                            "Entrarás con tu cuenta de Auth0: no necesitas contraseña de monA Bank")))
                    .andReturn().getResponse().getContentAsString();

            assertThat(FieldTags.tag(html, "username")).contains("name=\"username\"")
                    .containsPattern("aria-describedby=\"[^\"]*auth0-access-note[^\"]*\"");
            assertThat(html).containsPattern("<p [^>]*id=\"auth0-access-note\"[^>]*>");
        }

        @Test
        @DisplayName("Sin identidad pendiente, entrar o enviar el paso 2 lleva a /login?link-expired")
        void withoutPendingIdentityBothGetAndPostRedirect() throws Exception {
            session.removeAttribute(PendingIdentity.SESSION_ATTRIBUTE);

            mvc.perform(get("/signup/access").session(session)).andExpect(redirectedUrl("/login?link-expired"));
            mvc.perform(post("/signup/access").session(session).param("username", "ada"))
                    .andExpect(redirectedUrl("/login?link-expired"));
        }

        @Test
        @DisplayName("Un usuario válido basta, sin contraseña: pasa al paso 3 y renueva la identidad pendiente")
        void aValidUsernameAloneMovesOnAndRenewsThePendingIdentity() throws Exception {
            PendingIdentity before = pendingInSession();

            mvc.perform(post("/signup/access").session(session).param("username", "Ada"))
                    .andExpect(redirectedUrl("/signup/account"));

            assertThat(formInSession().getUsername()).isEqualTo("ada");
            assertThat(pendingInSession()).isEqualTo(new PendingIdentity(before.provider(), before.subject(),
                    before.email(), before.emailVerified(), clock.instant()));
        }

        @Test
        @DisplayName("Un usuario mal formado muestra su error como hoy, accesible, y no avanza")
        void aBadUsernameShowsItsErrorAndStays() throws Exception {
            PendingIdentity before = pendingInSession();

            String html = mvc.perform(post("/signup/access").session(session).param("username", "Ab"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/access"))
                    .andExpect(content().string(containsString("El usuario debe tener de 3 a 30")))
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).contains("id=\"username-error\"");
            assertThat(FieldTags.tag(html, "username")).contains("aria-invalid=\"true\"")
                    .containsPattern("aria-describedby=\"[^\"]*username-error[^\"]*\"")
                    .containsPattern("aria-describedby=\"[^\"]*auth0-access-note[^\"]*\"");
            assertThat(formInSession().isAccessDone()).isFalse();
            assertThat(pendingInSession()).isSameAs(before);
        }

        @Test
        @DisplayName("Un usuario en blanco es obligatorio también en modo Auth0")
        void aBlankUsernameIsRequired() throws Exception {
            mvc.perform(post("/signup/access").session(session).param("username", ""))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("El usuario es obligatorio")));
        }
    }

    @Nested
    @DisplayName("Paso 3 en modo Auth0")
    class Paso3 {

        @Test
        @DisplayName("Sin identidad pendiente, entrar en el paso 3 lleva a /login?link-expired")
        void withoutPendingIdentityTheGetRedirects() throws Exception {
            startAuth0Wizard();
            completeStep2();
            session.removeAttribute(PendingIdentity.SESSION_ATTRIBUTE);

            mvc.perform(get("/signup/account").session(session)).andExpect(redirectedUrl("/login?link-expired"));
        }

        @Test
        @DisplayName("Con identidad pendiente enseña el paso 3 y su formulario sale de htmx (hx-boost=\"false\")")
        void theStepFormLeavesHtmx() throws Exception {
            startAuth0Wizard();
            completeStep2();

            String html = mvc.perform(get("/signup/account").session(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).containsPattern("<form[^>]*hx-boost=\"false\"[^>]*action=\"/signup/account\"|"
                    + "<form[^>]*action=\"/signup/account\"[^>]*hx-boost=\"false\"");
        }
    }

    @Nested
    @DisplayName("Envío del paso 3 en modo Auth0")
    class Alta {

        private final AccountSummary opened = new AccountSummary(UUID.randomUUID(), "ES2199990001220000000001",
                "Ada Lovelace", "RETAIL", new BigDecimal("100.00"), "EUR");

        @BeforeEach
        void readyForStep3() throws Exception {
            startAuth0Wizard();
            completeStep2();
        }

        private MockHttpServletRequestBuilder submitStep3() {
            return post("/signup/account").session(session).param("initialDeposit", "100.00")
                    .param("currency", "EUR").param("conditionsAccepted", "true").with(request -> {
                        request.setRemoteAddr("203.0.113.9");
                        return request;
                    });
        }

        @Test
        @DisplayName("Con éxito da de alta con la identidad, quita la pendiente, termina el asistente y vuelve a Auth0 sin iniciar sesión")
        void successRegistersAndGoesBackToAuth0WithoutSigningIn() throws Exception {
            when(registration.registerWithExternalIdentity(any(SignUpCommand.class), any(PendingIdentity.class),
                    anyString())).thenReturn(opened);
            PendingIdentity renewed = pendingInSession();

            mvc.perform(submitStep3())
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/oauth2/authorization/auth0"))
                    .andExpect(flash().attributeCount(0));

            ArgumentCaptor<SignUpCommand> command = ArgumentCaptor.forClass(SignUpCommand.class);
            verify(registration).registerWithExternalIdentity(command.capture(), eq(renewed), eq("203.0.113.9"));
            assertThat(command.getValue().fullName()).isEqualTo("Ada Lovelace");
            assertThat(command.getValue().username()).isEqualTo("ada");
            assertThat(command.getValue().email()).isEqualTo("ada@example.com");
            assertThat(command.getValue().initialDeposit()).isEqualByComparingTo("100.00");
            verify(registration, never()).register(any(), any(), any());
            assertThat(pendingInSession()).isNull();
            assertThat(formInSession()).isNull();
            assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).isNull();
        }

        @Test
        @DisplayName("Sin identidad pendiente, el envío lleva a /login?link-expired y no da de alta nada")
        void withoutPendingIdentityNothingIsRegistered() throws Exception {
            session.removeAttribute(PendingIdentity.SESSION_ATTRIBUTE);

            mvc.perform(submitStep3()).andExpect(redirectedUrl("/login?link-expired"));

            verifyNoInteractions(registration);
        }

        @Test
        @DisplayName("Si la identidad caduca durante el alta, la quita y lleva a /login?link-expired")
        void anIdentityThatExpiresDuringTheSignUpRedirectsToLinkExpired() throws Exception {
            when(registration.registerWithExternalIdentity(any(), any(), any()))
                    .thenThrow(new PendingIdentityExpiredException("auth0"));

            mvc.perform(submitStep3()).andExpect(redirectedUrl("/login?link-expired"));

            assertThat(pendingInSession()).isNull();
        }

        @Test
        @DisplayName("Si la identidad se vinculó mientras tanto (otra pestaña), termina el asistente y vuelve a Auth0, que ya la encuentra")
        void anIdentityLinkedMeanwhileGoesBackToAuth0() throws Exception {
            when(registration.registerWithExternalIdentity(any(), any(), any()))
                    .thenThrow(new IdentityAlreadyLinkedException("auth0", "ada"));

            mvc.perform(submitStep3()).andExpect(redirectedUrl("/oauth2/authorization/auth0"));

            assertThat(pendingInSession()).isNull();
            assertThat(formInSession()).isNull();
        }

        @Test
        @DisplayName("Superado el límite de altas, el paso 3 se queda con el aviso y conserva la identidad pendiente")
        void overTheLimitStep3StaysWithTheNotice() throws Exception {
            when(registration.registerWithExternalIdentity(any(), any(), any()))
                    .thenThrow(new TooManySignUpsException(Duration.ofSeconds(25 * 60 + 1)));

            mvc.perform(submitStep3())
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/account"))
                    .andExpect(content().string(containsString(
                            "Demasiadas altas de clientes en este momento. Inténtalo de nuevo dentro de 26 minutos.")));

            assertThat(pendingInSession()).isNotNull();
        }

        @Test
        @DisplayName("Un usuario ocupado vuelve al paso 2 con el mensaje, sin tocar la identidad pendiente")
        void aTakenUsernameReturnsToStep2() throws Exception {
            var error = new UsernameTakenException("ada");
            when(registration.registerWithExternalIdentity(any(), any(), any())).thenThrow(error);

            mvc.perform(submitStep3())
                    .andExpect(redirectedUrl("/signup/access"))
                    .andExpect(flash().attribute("signUpError", error.getMessage()));

            assertThat(pendingInSession()).isNotNull();
            assertThat(formInSession().isAccessDone()).isFalse();
        }

        @Test
        @DisplayName("Un documento de otro cliente vuelve al paso 1 con el mensaje y el enlace de vinculación, no el del login")
        void anExistingCustomerReturnsToStep1() throws Exception {
            var error = new DuplicateCustomerException(new TaxId("12345678Z"));
            when(registration.registerWithExternalIdentity(any(), any(), any())).thenThrow(error);

            mvc.perform(submitStep3())
                    .andExpect(redirectedUrl("/signup"))
                    .andExpect(flash().attribute("signUpError", error.getMessage()))
                    .andExpect(flash().attribute("duplicateCustomer", true));

            mvc.perform(get("/signup").session(session).flashAttr("signUpError", error.getMessage())
                            .flashAttr("duplicateCustomer", true))
                    .andExpect(content().string(containsString("href=\"/login/link\"")))
                    .andExpect(content().string(not(containsString("href=\"/login?form\""))));
            assertThat(formInSession().isExternalIdentity()).isTrue();
        }

        @Test
        @DisplayName("Un error del dominio se queda en el paso 3 con su mensaje")
        void aDomainErrorStaysOnStep3() throws Exception {
            when(registration.registerWithExternalIdentity(any(), any(), any())).thenThrow(
                    new InsufficientInitialDepositException(MonetaryAmount.euros("10.00"),
                            MonetaryAmount.euros("50.00")));

            mvc.perform(submitStep3().param("initialDeposit", "10.00"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("signup/account"))
                    .andExpect(content().string(containsString("no alcanza el mínimo exigido")));
        }
    }
}
