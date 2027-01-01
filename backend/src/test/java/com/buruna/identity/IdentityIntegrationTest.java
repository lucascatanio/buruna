package com.buruna.identity;

import com.buruna.identity.application.authentication.TokenHash;
import com.buruna.identity.application.authentication.TokenService;
import com.buruna.identity.domain.PasswordResetToken;
import com.buruna.identity.domain.RefreshToken;
import com.buruna.identity.persistence.PasswordResetTokenRepository;
import com.buruna.identity.persistence.RefreshTokenRepository;
import com.buruna.shared.notification.EmailService;
import com.buruna.shared.notification.EmailSender;
import com.buruna.shared.security.PubSubPushAuthenticator;
import com.buruna.identity.domain.Email;
import com.buruna.identity.domain.Quota;
import com.buruna.identity.domain.Role;
import com.buruna.identity.domain.User;
import com.buruna.identity.domain.UserStatus;
import com.buruna.identity.domain.Username;
import com.buruna.identity.persistence.UserRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import dev.samstevens.totp.code.CodeGenerator;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Rede de segurança do Epic 3 (identity = fusão auth+user): reproduz em JUnit os
 * cenários do test-phase2.sh (register/login/admin/refresh/logout/delete) e amplia
 * com rotação de refresh token, 2FA TOTP e reset de senha.
 *
 * Vive em com.buruna.identity já antecipando a migração [3.2]; por ora importa das
 * packages auth/user (os imports são ajustados quando o código de produção migra).
 *
 * O teste de "refresh token antigo morre" reflete o COMPORTAMENTO REAL do código
 * (TokenService.validateAndRotateRefreshToken faz rotação: deleta o token usado e
 * emite um novo), não a documentação.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
@Testcontainers
@Import(IdentityIntegrationTest.TestConfig.class)
class IdentityIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    /** Emails são externos: substituídos por um no-op para hermeticidade. */
    @TestConfiguration
    static class TestConfig {
        @Bean
        @Primary
        EmailSender fakeEmailSender() {
            return (to, subject, body) -> { };
        }
    }

    private static final String KNOWN_PASSWORD = "Password@123";
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final AtomicInteger IP_SEQ = new AtomicInteger();
    private static final String REFRESH_COOKIE = "buruna_refresh";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired PasswordResetTokenRepository passwordResetTokenRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TokenService tokenService;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbcTemplate;

    User admin;
    User activeUser;
    User pendingUser;
    User inactiveUser;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAllInBatch();
        passwordResetTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        admin = userRepository.save(buildUser("admin@id.test", "idAdmin", Role.ADMIN, UserStatus.ACTIVE));
        activeUser = userRepository.save(buildUser("active@id.test", "idActive", Role.READER, UserStatus.ACTIVE));
        pendingUser = userRepository.save(buildUser("pending@id.test", "idPending", Role.READER, UserStatus.PENDING));
        inactiveUser = userRepository.save(buildUser("inactive@id.test", "idInactive", Role.READER, UserStatus.INACTIVE));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    RequestPostProcessor auth(User user) {
        return authentication(new UsernamePasswordAuthenticationToken(
                user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        ));
    }

    User buildUser(String email, String username, Role role, UserStatus status) {
        User u = User.register(Email.of(email), Username.of(username),
                passwordEncoder.encode(KNOWN_PASSWORD), "test", Quota.of(new BigDecimal("2.00")));
        u.changeRole(role);
        u.changeStatus(status);
        return u;
    }

    /** IP único por chamada para que cenários funcionais nunca disparem rate-limit. */
    static String uniqueIp() {
        int n = IP_SEQ.incrementAndGet();
        return String.format("10.%d.%d.%d", (n >> 16) & 0xFF, (n >> 8) & 0xFF, n & 0xFF);
    }

    JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    String registerJson(String email, String username) {
        return """
                {"email":"%s","username":"%s","password":"%s","presentationMessage":"oi","captchaToken":"dummy"}
                """.formatted(email, username, KNOWN_PASSWORD);
    }

    MvcResult register(String json) throws Exception {
        return mockMvc.perform(post("/auth/register")
                        .header("X-Forwarded-For", uniqueIp())
                        .contentType(JSON).content(json))
                .andReturn();
    }

    MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/auth/login")
                        .header("X-Forwarded-For", uniqueIp())
                        .contentType(JSON)
                        .content("""
                                {"email":"%s","password":"%s"}""".formatted(email, password)))
                .andReturn();
    }

    String loginAndGetRefreshToken(String email) throws Exception {
        MvcResult result = login(email, KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return extractRefreshCookieValue(result);
    }

    MvcResult refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie(REFRESH_COOKIE, refreshToken)))
                .andReturn();
    }

    String extractRefreshCookieValue(MvcResult result) {
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).as("Set-Cookie de %s", REFRESH_COOKIE).isNotNull();
        String prefix = REFRESH_COOKIE + "=";
        int start = setCookie.indexOf(prefix) + prefix.length();
        int end = setCookie.indexOf(';', start);
        return end == -1 ? setCookie.substring(start) : setCookie.substring(start, end);
    }

    String currentTotpCode(String secret) throws Exception {
        CodeGenerator generator = new DefaultCodeGenerator();
        long counter = Math.floorDiv(new SystemTimeProvider().getTime(), 30);
        return generator.generate(secret, counter);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Registro — POST /auth/register
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void register_validPayload_returns201_andPersistsPendingReader() throws Exception {
        MvcResult result = register(registerJson("novo@id.test", "novoUser"));
        assertThat(result.getResponse().getStatus()).isEqualTo(201);

        User created = userRepository.findByEmail("novo@id.test").orElseThrow();
        assertThat(created.getStatus()).isEqualTo(UserStatus.PENDING);
        assertThat(created.getRole()).isEqualTo(Role.READER);
    }

    @Test
    void shouldReturn201AndCreateNoUser_whenEmailIsAlreadyRegistered() throws Exception {
        long before = userRepository.count();

        // 201 como um cadastro novo: um 409 aqui revelaria quais e-mails têm conta
        MvcResult result = register(registerJson("active@id.test", "outroUsername"));

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        assertThat(userRepository.count()).isEqualTo(before);
        assertThat(userRepository.existsByUsername("outroUsername")).isFalse();
    }

    @Test
    void shouldReturn201_whenEmailAndUsernameAreBothTaken() throws Exception {
        // o e-mail é checado antes: o 409 do username não pode denunciar o e-mail
        MvcResult result = register(registerJson("active@id.test", "idPending"));

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    void register_duplicateUsername_returns409() throws Exception {
        MvcResult result = register(registerJson("outro@id.test", "idActive"));
        assertThat(result.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void register_invalidEmail_returns400() throws Exception {
        MvcResult result = register(registerJson("nao-eh-email", "validUsername"));
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void register_shortPassword_returns400() throws Exception {
        String json = """
                {"email":"curto@id.test","username":"curtoUser","password":"123","presentationMessage":"oi","captchaToken":"dummy"}""";
        MvcResult result = register(json);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void register_missingCaptcha_returns400() throws Exception {
        String json = """
                {"email":"semcaptcha@id.test","username":"semCaptcha","password":"%s","presentationMessage":"oi"}"""
                .formatted(KNOWN_PASSWORD);
        MvcResult result = register(json);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void register_avatarWithDisallowedContentType_returns400() throws Exception {
        // StorageUploadHelper.uploadBase64Image aceitava qualquer content-type do data URI
        // (achado de baixa severidade): um avatar text/html seria salvo no bucket com
        // extensão .html e servido depois com esse content-type. Só image/png|jpeg|webp
        // são aceitos agora.
        String json = """
                {"email":"avatarhtml@id.test","username":"avatarHtmlUser","password":"%s","presentationMessage":"oi","captchaToken":"dummy","avatarBase64":"data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg=="}"""
                .formatted(KNOWN_PASSWORD);
        MvcResult result = register(json);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(userRepository.existsByEmail("avatarhtml@id.test")).isFalse();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Login — POST /auth/login
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void login_activeUser_returns200_withAccessTokenBody_andHttpOnlyRefreshCookie() throws Exception {
        MvcResult result = login("active@id.test", KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);

        JsonNode body = body(result);
        assertThat(body.get("accessToken").asString()).isNotBlank();
        assertThat(body.has("refreshToken")).isFalse();
        // Formato do JSON (FR-009 da spec 003): campos nulos somem (@JsonInclude(NON_NULL)) e o
        // refresh token nunca vai no corpo (@JsonIgnore).
        assertThat(result.getResponse().getContentAsString())
                .contains("\"requires2FA\":false", "\"accessToken\":")
                .doesNotContain("tempToken", "refreshToken");

        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).isNotNull();
        assertThat(setCookie).contains(REFRESH_COOKIE + "=");
        assertThat(setCookie).contains("HttpOnly");
        assertThat(setCookie).contains("SameSite=Strict");
        assertThat(setCookie).contains("Path=/api/auth");
    }

    @Test
    void login_pendingUser_returns403() throws Exception {
        MvcResult result = login("pending@id.test", KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(result).get("message").asString()).isEqualTo("Seu cadastro ainda não foi aprovado.");
    }

    @Test
    void login_inactiveUser_returns403() throws Exception {
        MvcResult result = login("inactive@id.test", KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(result).get("message").asString()).isEqualTo("Sua conta foi desativada.");
    }

    @Test
    void shouldAnswerValidationInPortuguese_whenClientAsksForEnglish() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .header("Accept-Language", "en-US")
                        .contentType(JSON)
                        .content("{\"email\":\"active@id.test\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("não deve estar em branco"));
    }

    @Test
    void login_wrongPassword_returns401() throws Exception {
        MvcResult result = login("active@id.test", "WrongPassword!");
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void login_nonexistentEmail_returns401() throws Exception {
        MvcResult result = login("ninguem@id.test", KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void login_with2FAEnabled_returns200_requires2FA_withoutAccessToken() throws Exception {
        enableTotp(activeUser);

        MvcResult result = login("active@id.test", KNOWN_PASSWORD);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = body(result);
        assertThat(body.get("requires2FA").asBoolean()).isTrue();
        assertThat(body.get("tempToken").asString()).isNotBlank();
        assertThat(body.has("accessToken")).isFalse();
        // Sem 2FA concluído ainda não há sessão — nenhum cookie de refresh é emitido.
        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Refresh — POST /auth/refresh  (rotação)
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void refresh_validToken_returns200_withNewAccessToken_andRotatedCookie() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");

        MvcResult result = refresh(r1);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = body(result);
        assertThat(body.get("accessToken").asString()).isNotBlank();
        assertThat(body.has("refreshToken")).isFalse();
        assertThat(extractRefreshCookieValue(result)).isNotBlank();
    }

    @Test
    void refresh_rotates_oldCookieDies_newCookieWorks() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");

        // Rotação: R1 -> R2; R1 é deletado.
        MvcResult rotated = refresh(r1);
        assertThat(rotated.getResponse().getStatus()).isEqualTo(200);
        String r2 = extractRefreshCookieValue(rotated);
        assertThat(r2).isNotEqualTo(r1);

        // Reusar R1 (antigo) deve falhar: já não existe.
        assertThat(refresh(r1).getResponse().getStatus()).isEqualTo(401);

        // R2 (novo) continua válido.
        assertThat(refresh(r2).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void refresh_expiredToken_returns401() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");

        RefreshToken token = refreshTokenRepository.findByToken(TokenHash.sha256Hex(r1)).orElseThrow();
        token.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        refreshTokenRepository.save(token);

        assertThat(refresh(r1).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refresh_invalidToken_returns401() throws Exception {
        assertThat(refresh("nao-existe-este-token").getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refresh_withoutCookie_returns401() throws Exception {
        mockMvc.perform(post("/auth/refresh"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshToken_persistedValue_differsFromCookieValue() throws Exception {
        // Um vazamento do banco não pode dar acesso à sessão — a
        // coluna guarda o SHA-256 do valor que o navegador de fato tem no cookie.
        String rawRefreshToken = loginAndGetRefreshToken("active@id.test");

        List<RefreshToken> stored = refreshTokenRepository.findAll();
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getToken())
                .isNotEqualTo(rawRefreshToken)
                .isEqualTo(TokenHash.sha256Hex(rawRefreshToken));
    }

    @Test
    void refresh_userBecameInactive_returns403() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");

        activeUser.deactivate();
        userRepository.save(activeUser);

        assertThat(refresh(r1).getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void refresh_afterReLogin_previousTokenDies() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");
        // Novo login deleta o refresh anterior (um por usuário).
        loginAndGetRefreshToken("active@id.test");

        assertThat(refresh(r1).getResponse().getStatus()).isEqualTo(401);
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Autorização — JwtFilter com Bearer real (sem o postprocessor `auth()`)
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void accessToken_deactivatedUser_returns401_onNextRequest() throws Exception {
        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String accessToken = body(loginResult).get("accessToken").asString();

        mockMvc.perform(get("/auth/2fa/status")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        User persisted = userRepository.findById(activeUser.getId()).orElseThrow();
        persisted.deactivate();
        userRepository.save(persisted);

        mockMvc.perform(get("/auth/2fa/status")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Logout — POST /auth/logout
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void logout_withoutAuth_returns401() throws Exception {
        mockMvc.perform(post("/auth/logout"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logout_returns204_andInvalidatesRefreshToken_andClearsCookie() throws Exception {
        String r1 = loginAndGetRefreshToken("active@id.test");

        MvcResult result = mockMvc.perform(post("/auth/logout")
                        .with(auth(activeUser))
                        .cookie(new Cookie(REFRESH_COOKIE, r1)))
                .andExpect(status().isNoContent())
                .andReturn();

        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).contains("Max-Age=0");

        assertThat(refresh(r1).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void logout_withoutCookie_returns204_idempotent() throws Exception {
        mockMvc.perform(post("/auth/logout").with(auth(activeUser)))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldReturn204_whenLoggingOutWithAlreadyDeletedRefreshToken() throws Exception {
        String rawToken = loginAndGetRefreshToken("active@id.test");

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth/logout")
                            .with(auth(activeUser))
                            .cookie(new Cookie(REFRESH_COOKIE, rawToken)))
                    .andExpect(status().isNoContent());
        }
    }

    // A corrida da #125: outra transação apaga o token entre a leitura e o flush desta.
    // O DELETE por JDBC, na mesma conexão e antes do commit, faz o papel dela.

    @Test
    void shouldNotFail_whenRefreshTokenIsDeletedConcurrentlyDuringLogout() throws Exception {
        String rawToken = loginAndGetRefreshToken("active@id.test");
        String tokenHash = TokenHash.sha256Hex(rawToken);

        assertThatCode(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            tokenService.deleteRefreshToken(rawToken);
            jdbcTemplate.update("DELETE FROM refresh_tokens WHERE token = ?", tokenHash);
        })).doesNotThrowAnyException();

        assertThat(refreshTokenRepository.findByToken(tokenHash)).isEmpty();
    }

    @Test
    void shouldNotFail_whenRefreshTokenIsDeletedConcurrentlyDuringRefresh() throws Exception {
        String rawToken = loginAndGetRefreshToken("active@id.test");
        String tokenHash = TokenHash.sha256Hex(rawToken);

        assertThatCode(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            tokenService.validateAndRotateRefreshToken(rawToken);
            jdbcTemplate.update("DELETE FROM refresh_tokens WHERE token = ?", tokenHash);
        })).doesNotThrowAnyException();

        assertThat(refreshTokenRepository.findByToken(tokenHash)).isEmpty();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Delete account — DELETE /auth/account
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void deleteAccount_withoutAuth_returns401() throws Exception {
        mockMvc.perform(delete("/auth/account"))
                .andExpect(status().isUnauthorized());
    }

    /** DELETE /auth/account com IP único: o rate limit (5/hora) é compartilhado entre os testes. */
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder deleteAccount(User user, String body) {
        return delete("/auth/account").with(auth(user))
                .header("X-Forwarded-For", uniqueIp())
                .contentType(JSON).content(body);
    }

    static String deleteBody(String password, String totpCode) {
        return totpCode == null
                ? "{\"password\":\"%s\"}".formatted(password)
                : "{\"password\":\"%s\",\"totpCode\":\"%s\"}".formatted(password, totpCode);
    }

    @Test
    void shouldAnonymizeAndRemoveTokens_whenPasswordIsCorrect() throws Exception {
        loginAndGetRefreshToken("active@id.test");
        createResetToken(activeUser);

        mockMvc.perform(deleteAccount(activeUser, deleteBody(KNOWN_PASSWORD, null)))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));

        User deleted = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(deleted.getStatus()).isEqualTo(UserStatus.DELETED);
        assertThat(deleted.getEmail()).isEqualTo("removido-" + activeUser.getId() + "@buruna.invalid");
        assertThat(deleted.getUsername()).isEqualTo("removido-" + activeUser.getId());
        assertThat(refreshTokenRepository.findAll()).isEmpty();
        assertThat(passwordResetTokenRepository.findAll()).isEmpty();
        assertThat(login("active@id.test", KNOWN_PASSWORD).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void shouldReturn403AndKeepAccount_whenPasswordIsWrong() throws Exception {
        mockMvc.perform(deleteAccount(activeUser, deleteBody("Wrong@123", null)))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(activeUser.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void shouldReturn400_whenPasswordIsMissing() throws Exception {
        mockMvc.perform(deleteAccount(activeUser, "{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturn403_whenTotpEnabledAndCodeMissing() throws Exception {
        enableTotp(activeUser);

        mockMvc.perform(deleteAccount(activeUser, deleteBody(KNOWN_PASSWORD, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturn403AndCountFailure_whenTotpCodeIsWrong() throws Exception {
        enableTotp(activeUser);

        mockMvc.perform(deleteAccount(activeUser, deleteBody(KNOWN_PASSWORD, "000000")))
                .andExpect(status().isForbidden());

        User user = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        // a falha fica gravada mesmo com a exceção (noRollbackFor)
        assertThat(user.getTotpFailedAttempts()).isEqualTo(1);
    }

    @Test
    void shouldAnonymize_whenTotpEnabledAndCodeIsCorrect() throws Exception {
        String secret = enableTotp(activeUser);

        mockMvc.perform(deleteAccount(activeUser, deleteBody(KNOWN_PASSWORD, currentTotpCode(secret))))
                .andExpect(status().isNoContent());

        User deleted = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(deleted.getStatus()).isEqualTo(UserStatus.DELETED);
        assertThat(deleted.isTotpEnabled()).isFalse();
    }

    @Test
    void shouldReturn409_whenAdminChangesStatusOfDeletedAccount() throws Exception {
        mockMvc.perform(deleteAccount(activeUser, deleteBody(KNOWN_PASSWORD, null)))
                .andExpect(status().isNoContent());

        mockMvc.perform(patch("/admin/users/{id}/status", activeUser.getId())
                        .with(auth(admin))
                        .contentType(JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict());
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Admin — /admin/users
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void admin_list_withoutAuth_returns401() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void admin_list_asNonAdmin_returns403() throws Exception {
        mockMvc.perform(get("/admin/users").with(auth(activeUser)))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_list_asAdmin_returns200() throws Exception {
        mockMvc.perform(get("/admin/users").with(auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void admin_listPending_asAdmin_returns200() throws Exception {
        mockMvc.perform(get("/admin/users/pending").with(auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void admin_getById_asAdmin_returns200() throws Exception {
        mockMvc.perform(get("/admin/users/{id}", pendingUser.getId()).with(auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pendingUser.getId().toString()));
    }

    @Test
    void admin_getById_nonexistent_returns404() throws Exception {
        mockMvc.perform(get("/admin/users/{id}", UUID.randomUUID()).with(auth(admin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void admin_approve_pendingUser_returns204_andActivates() throws Exception {
        mockMvc.perform(post("/admin/users/{id}/approve", pendingUser.getId()).with(auth(admin)))
                .andExpect(status().isNoContent());

        assertThat(userRepository.findById(pendingUser.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void admin_approve_alreadyActive_returns409() throws Exception {
        mockMvc.perform(post("/admin/users/{id}/approve", activeUser.getId()).with(auth(admin)))
                .andExpect(status().isConflict());
    }

    @Test
    void admin_approve_nonexistent_returns404() throws Exception {
        mockMvc.perform(post("/admin/users/{id}/approve", UUID.randomUUID()).with(auth(admin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void admin_reject_pendingUser_returns204_andDeletes() throws Exception {
        mockMvc.perform(post("/admin/users/{id}/reject", pendingUser.getId())
                        .with(auth(admin))
                        .contentType(JSON)
                        .content("{\"reason\":\"spam\"}"))
                .andExpect(status().isNoContent());

        assertThat(userRepository.findById(pendingUser.getId())).isEmpty();
    }

    @Test
    void admin_updateRole_returns200() throws Exception {
        mockMvc.perform(patch("/admin/users/{id}/role", activeUser.getId())
                        .with(auth(admin))
                        .contentType(JSON)
                        .content("{\"role\":\"COLLABORATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("COLLABORATOR"));
    }

    @Test
    void admin_updateStatus_returns200() throws Exception {
        mockMvc.perform(patch("/admin/users/{id}/status", activeUser.getId())
                        .with(auth(admin))
                        .contentType(JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
    }

    @Test
    void admin_updateQuota_returns200() throws Exception {
        mockMvc.perform(patch("/admin/users/{id}/quota", activeUser.getId())
                        .with(auth(admin))
                        .contentType(JSON)
                        .content("{\"quotaGb\":10.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotaGb").value(10.5));
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  2FA — /auth/2fa/**
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void twoFA_setup_returns200_withSecretAndQrUri() throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/2fa/setup").with(auth(activeUser)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = body(result);
        assertThat(body.get("secret").asString()).isNotBlank();
        assertThat(body.get("qrUri").asString()).isNotBlank();
    }

    @Test
    void twoFA_verify_validCode_enables2FA() throws Exception {
        MvcResult setup = mockMvc.perform(post("/auth/2fa/setup").with(auth(activeUser)))
                .andExpect(status().isOk())
                .andReturn();
        String secret = body(setup).get("secret").asString();

        mockMvc.perform(post("/auth/2fa/verify")
                        .with(auth(activeUser))
                        .contentType(JSON)
                        .content("""
                                {"code":"%s"}""".formatted(currentTotpCode(secret))))
                .andExpect(status().isOk());

        assertThat(userRepository.findById(activeUser.getId()).orElseThrow().isTotpEnabled()).isTrue();
    }

    @Test
    void shouldReturn403AndCountFailure_whenVerifyingWithWrongCode() throws Exception {
        mockMvc.perform(post("/auth/2fa/setup").with(auth(activeUser)))
                .andExpect(status().isOk());

        // 403, não 401: o usuário está autenticado, e um 401 faria o frontend dar refresh
        // e reenviar o código, contando a falha duas vezes.
        mockMvc.perform(post("/auth/2fa/verify")
                        .with(auth(activeUser))
                        .contentType(JSON)
                        .content("{\"code\":\"000000\"}"))
                .andExpect(status().isForbidden());

        User user = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(user.isTotpEnabled()).isFalse();
        // a falha fica gravada mesmo com a exceção (noRollbackFor)
        assertThat(user.getTotpFailedAttempts()).isEqualTo(1);
    }

    @Test
    void twoFA_status_reflectsEnabledState() throws Exception {
        mockMvc.perform(get("/auth/2fa/status").with(auth(activeUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totpEnabled").value(false));

        enableTotp(activeUser);

        mockMvc.perform(get("/auth/2fa/status").with(auth(activeUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totpEnabled").value(true));
    }

    @Test
    void twoFA_authenticate_validCode_returns200_withAccessTokenBody_andRefreshCookie() throws Exception {
        String secret = enableTotp(activeUser);

        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();

        MvcResult result = mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, currentTotpCode(secret))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = body(result);
        assertThat(body.get("accessToken").asString()).isNotBlank();
        assertThat(body.has("refreshToken")).isFalse();
        assertThat(extractRefreshCookieValue(result)).isNotBlank();
    }

    @Test
    void twoFA_authenticate_invalidCode_returns401() throws Exception {
        enableTotp(activeUser);

        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();

        mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"000000"}""".formatted(tempToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void twoFA_authenticate_reusingAcceptedCode_returns401() throws Exception {
        // O tempToken continua válido por 5 minutos (não é consumido no
        // uso), então sem controle de replay o MESMO código correto autenticaria
        // de novo dentro da mesma janela de 30s.
        String secret = enableTotp(activeUser);
        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();
        String code = currentTotpCode(secret);

        mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, code)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, code)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturn403_whenUserDeactivatedBetweenPasswordAndTotpSteps() throws Exception {
        // O tempToken vale 5 minutos: quem for desativado entre a senha e o código
        // não pode receber tokens no segundo passo.
        String secret = enableTotp(activeUser);
        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();

        User user = userRepository.findById(activeUser.getId()).orElseThrow();
        user.deactivate();
        userRepository.save(user);

        MvcResult result = mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, currentTotpCode(secret))))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void twoFA_authenticate_fifthInvalidAttempt_locksAndRejectsCorrectCodeWith429() throws Exception {
        String secret = enableTotp(activeUser);
        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/auth/2fa/authenticate")
                            .contentType(JSON)
                            .content("""
                                    {"tempToken":"%s","totpCode":"000000"}""".formatted(tempToken)))
                    .andExpect(status().isUnauthorized());
        }

        // Bloqueado por 15 minutos — nem o código CORRETO passa agora.
        mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, currentTotpCode(secret))))
                .andExpect(status().isTooManyRequests());

        // O contador/bloqueio foi persistido apesar do rollback padrão de
        // BadCredentialsException (noRollbackFor).
        User persisted = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(persisted.getTotpLockedUntil()).isNotNull();
    }

    @Test
    void twoFA_tempToken_cannotBeUsedAsAccessToken_returns401() throws Exception {
        enableTotp(activeUser);

        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();

        // O tempToken (purpose=2fa) tem que ser recusado como Bearer de
        // um endpoint autenticado comum — senão a 2FA fica inútil.
        mockMvc.perform(get("/auth/2fa/status")
                        .header("Authorization", "Bearer " + tempToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void twoFA_disable_validCode_disables2FA() throws Exception {
        String secret = enableTotp(activeUser);

        mockMvc.perform(post("/auth/2fa/disable")
                        .with(auth(activeUser))
                        .contentType(JSON)
                        .content("""
                                {"code":"%s"}""".formatted(currentTotpCode(secret))))
                .andExpect(status().isOk());

        assertThat(userRepository.findById(activeUser.getId()).orElseThrow().isTotpEnabled()).isFalse();
    }

    @Test
    void shouldReturn403AndCountFailure_whenDisablingWithWrongCode() throws Exception {
        enableTotp(activeUser);

        mockMvc.perform(post("/auth/2fa/disable")
                        .with(auth(activeUser))
                        .contentType(JSON)
                        .content("{\"code\":\"000000\"}"))
                .andExpect(status().isForbidden());

        User user = userRepository.findById(activeUser.getId()).orElseThrow();
        assertThat(user.isTotpEnabled()).isTrue();
        assertThat(user.getTotpFailedAttempts()).isEqualTo(1);
    }

    @Test
    void shouldReturn403_whenDisablingWithAlreadyUsedCode() throws Exception {
        String secret = enableTotp(activeUser);
        MvcResult loginResult = login("active@id.test", KNOWN_PASSWORD);
        String tempToken = body(loginResult).get("tempToken").asString();
        String code = currentTotpCode(secret);
        mockMvc.perform(post("/auth/2fa/authenticate")
                        .contentType(JSON)
                        .content("""
                                {"tempToken":"%s","totpCode":"%s"}""".formatted(tempToken, code)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/auth/2fa/disable")
                        .with(auth(activeUser))
                        .contentType(JSON)
                        .content("""
                                {"code":"%s"}""".formatted(code)))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(activeUser.getId()).orElseThrow().isTotpEnabled()).isTrue();
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Password reset — /auth/password/**
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void forgot_activeUser_returns200_andCreatesHashedToken() throws Exception {
        mockMvc.perform(post("/auth/password/forgot")
                        .header("X-Forwarded-For", uniqueIp())
                        .contentType(JSON)
                        .content("{\"email\":\"active@id.test\"}"))
                .andExpect(status().isOk());

        List<PasswordResetToken> tokens = passwordResetTokenRepository.findAll();
        assertThat(tokens).hasSize(1);
        // O e-mail (mockado) recebe o valor em claro; o banco só vê
        // o SHA-256 dele (64 chars hex), nunca o token usável.
        assertThat(tokens.get(0).getToken()).matches("[0-9a-f]{64}");
    }

    @Test
    void forgot_nonexistentEmail_returns200_noToken() throws Exception {
        mockMvc.perform(post("/auth/password/forgot")
                        .header("X-Forwarded-For", uniqueIp())
                        .contentType(JSON)
                        .content("{\"email\":\"ninguem@id.test\"}"))
                .andExpect(status().isOk());

        assertThat(passwordResetTokenRepository.findAll()).isEmpty();
    }

    @Test
    void forgot_inactiveUser_returns200_noToken() throws Exception {
        mockMvc.perform(post("/auth/password/forgot")
                        .header("X-Forwarded-For", uniqueIp())
                        .contentType(JSON)
                        .content("{\"email\":\"inactive@id.test\"}"))
                .andExpect(status().isOk());

        assertThat(passwordResetTokenRepository.findAll()).isEmpty();
    }

    @Test
    void resetInfo_validToken_returns200_totpNotRequired() throws Exception {
        String token = createResetToken(activeUser);

        mockMvc.perform(post("/auth/password/reset-info")
                        .contentType(JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totpRequired").value(false));
    }

    @Test
    void resetInfo_invalidToken_returns401() throws Exception {
        mockMvc.perform(post("/auth/password/reset-info")
                        .contentType(JSON)
                        .content("{\"token\":\"nao-existe\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetInfo_usedToken_returns401() throws Exception {
        String token = createResetToken(activeUser);
        PasswordResetToken prt = passwordResetTokenRepository.findByToken(TokenHash.sha256Hex(token)).orElseThrow();
        prt.setUsedAt(OffsetDateTime.now());
        passwordResetTokenRepository.save(prt);

        mockMvc.perform(post("/auth/password/reset-info")
                        .contentType(JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetInfo_expiredToken_returns401() throws Exception {
        String token = createResetToken(activeUser);
        PasswordResetToken prt = passwordResetTokenRepository.findByToken(TokenHash.sha256Hex(token)).orElseThrow();
        prt.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        passwordResetTokenRepository.save(prt);

        mockMvc.perform(post("/auth/password/reset-info")
                        .contentType(JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetPassword_validToken_changesPassword_andInvalidatesTokens() throws Exception {
        loginAndGetRefreshToken("active@id.test");
        String token = createResetToken(activeUser);

        mockMvc.perform(post("/auth/password/reset")
                        .contentType(JSON)
                        .content("""
                                {"token":"%s","newPassword":"NovaSenha@123"}""".formatted(token)))
                .andExpect(status().isOk());

        // Refresh tokens do usuário foram invalidados.
        assertThat(refreshTokenRepository.findAll()).isEmpty();
        // Nova senha funciona.
        assertThat(login("active@id.test", "NovaSenha@123").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void resetPassword_usedToken_returns401() throws Exception {
        String token = createResetToken(activeUser);
        mockMvc.perform(post("/auth/password/reset")
                .contentType(JSON)
                .content("""
                        {"token":"%s","newPassword":"NovaSenha@123"}""".formatted(token)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/auth/password/reset")
                        .contentType(JSON)
                        .content("""
                                {"token":"%s","newPassword":"OutraSenha@123"}""".formatted(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetPassword_expiredToken_returns401() throws Exception {
        String token = createResetToken(activeUser);
        PasswordResetToken prt = passwordResetTokenRepository.findByToken(TokenHash.sha256Hex(token)).orElseThrow();
        prt.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        passwordResetTokenRepository.save(prt);

        mockMvc.perform(post("/auth/password/reset")
                        .contentType(JSON)
                        .content("""
                                {"token":"%s","newPassword":"NovaSenha@123"}""".formatted(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetPassword_2faEnabled_missingCode_returns401() throws Exception {
        enableTotp(activeUser);
        String token = createResetToken(activeUser);

        mockMvc.perform(post("/auth/password/reset")
                        .contentType(JSON)
                        .content("""
                                {"token":"%s","newPassword":"NovaSenha@123"}""".formatted(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resetPassword_2faEnabled_validCode_returns200() throws Exception {
        String secret = enableTotp(activeUser);
        String token = createResetToken(activeUser);

        mockMvc.perform(post("/auth/password/reset")
                        .contentType(JSON)
                        .content("""
                                {"token":"%s","newPassword":"NovaSenha@123","totpCode":"%s"}"""
                                .formatted(token, currentTotpCode(secret))))
                .andExpect(status().isOk());
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Rate limit — POST /auth/register
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    void register_rateLimit_sixthFromSameIp_returns429() throws Exception {
        String pinnedIp = "192.0.2.1";
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/auth/register")
                            .header("X-Forwarded-For", pinnedIp)
                            .contentType(JSON)
                            .content(registerJson("rl" + i + "@id.test", "rlUser" + i)))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/auth/register")
                        .header("X-Forwarded-For", pinnedIp)
                        .contentType(JSON)
                        .content(registerJson("rl5@id.test", "rlUser5")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Muitas tentativas. Tente de novo mais tarde."));
    }

    // ── helpers de domínio ──────────────────────────────────────────────────

    /** Habilita 2FA diretamente no banco e devolve o secret usado. */
    String enableTotp(User user) {
        String secret = new DefaultSecretGenerator().generate();
        User persisted = userRepository.findById(user.getId()).orElseThrow();
        persisted.startTotpSetup(secret);
        persisted.enableTotp();
        userRepository.save(persisted);
        return secret;
    }

    /**
     * Cria um token de reset de senha válido para o usuário e devolve o valor BRUTO
     * (o que o usuário receberia por e-mail) — o banco guarda só o hash, espelhando
     * {@code AccountService.forgotPassword}.
     */
    String createResetToken(User user) {
        User persisted = userRepository.findById(user.getId()).orElseThrow();
        String rawToken = UUID.randomUUID().toString();
        PasswordResetToken prt = new PasswordResetToken();
        prt.setUser(persisted);
        prt.setToken(TokenHash.sha256Hex(rawToken));
        prt.setExpiresAt(OffsetDateTime.now().plusHours(1));
        passwordResetTokenRepository.save(prt);
        return rawToken;
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  Push do Pub/Sub — POST /internal/pubsub/password-reset
    //
    //  O profile local (ativo neste teste) usa InlinePasswordResetRequests, então os
    //  testes de /auth/password/forgot acima não passam pelo Pub/Sub. Este bloco testa
    //  o outro lado do fluxo B3 (ADR-42) diretamente: o endpoint que a push subscription
    //  chamaria em produção. PubSubPushAuthenticator real, sem app.pubsub.push-audience/
    //  push-service-account configurados, recusaria todo push — por isso é mockado aqui
    //  para simular verify() autorizando ou rejeitando.
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    class RegisterNotifications {

        // @MockitoBean força um ApplicationContext próprio (ver PasswordResetPush)
        @Autowired
        MockMvc mockMvc;

        @MockitoBean
        EmailService emailService;

        int registerStatus(String json) throws Exception {
            return mockMvc.perform(post("/auth/register")
                            .header("X-Forwarded-For", uniqueIp())
                            .contentType(JSON).content(json))
                    .andReturn().getResponse().getStatus();
        }

        @Test
        void shouldNotifyOwnerAndNotAdmins_whenEmailIsAlreadyRegistered() throws Exception {
            assertThat(registerStatus(registerJson("active@id.test", "outroUsername"))).isEqualTo(201);

            verify(emailService).sendExistingAccountNotice(eq("active@id.test"), eq("idActive"),
                    endsWith("/login"), endsWith("/forgot-password"));
            verify(emailService, never()).sendNewRegistrationNotification(anyList(), anyString(), anyString());
        }

        @Test
        void shouldNotifyAdminsAndNotSendNotice_whenEmailIsNew() throws Exception {
            assertThat(registerStatus(registerJson("inedito@id.test", "ineditoUser"))).isEqualTo(201);

            verify(emailService).sendNewRegistrationNotification(anyList(), eq("ineditoUser"), eq("inedito@id.test"));
            verify(emailService, never()).sendExistingAccountNotice(anyString(), anyString(), anyString(), anyString());
        }
    }

    @Nested
    class PasswordResetPush {

        // @MockitoBean força um ApplicationContext próprio para esta classe aninhada,
        // separado do da IdentityIntegrationTest externa. Um MockMvc próprio (em vez do
        // herdado por referência ao mockMvc da instância externa, que fica preso ao
        // contexto original sem o mock) garante que as chamadas atravessem o filter
        // chain montado sobre o contexto com o PubSubPushAuthenticator substituído.
        @Autowired
        MockMvc mockMvc;

        @MockitoBean
        PubSubPushAuthenticator pubSubPushAuthenticator;

        String pushEnvelope(String email) {
            String messageJson = "{\"email\":\"%s\"}".formatted(email);
            String data = Base64.getEncoder().encodeToString(messageJson.getBytes(StandardCharsets.UTF_8));
            return """
                    {"message":{"data":"%s","messageId":"m1"},"subscription":"projects/p/subscriptions/password-reset-push"}"""
                    .formatted(data);
        }

        @Test
        void push_verifyRejects_returns401_andCreatesNoToken() throws Exception {
            doThrow(new BadCredentialsException("token inválido"))
                    .when(pubSubPushAuthenticator).verify(any());

            mockMvc.perform(post("/internal/pubsub/password-reset")
                            .contentType(JSON)
                            .content(pushEnvelope("active@id.test")))
                    .andExpect(status().isUnauthorized());

            assertThat(passwordResetTokenRepository.findAll()).isEmpty();
        }

        @Test
        void push_validForActiveUser_returns204_andCreatesToken() throws Exception {
            mockMvc.perform(post("/internal/pubsub/password-reset")
                            .header("Authorization", "Bearer valido")
                            .contentType(JSON)
                            .content(pushEnvelope("active@id.test")))
                    .andExpect(status().isNoContent());

            List<PasswordResetToken> tokens = passwordResetTokenRepository.findAll();
            assertThat(tokens).hasSize(1);
            assertThat(tokens.get(0).getUser().getId()).isEqualTo(activeUser.getId());
        }

        @Test
        void push_validForNonexistentEmail_returns204_andCreatesNoToken() throws Exception {
            mockMvc.perform(post("/internal/pubsub/password-reset")
                            .header("Authorization", "Bearer valido")
                            .contentType(JSON)
                            .content(pushEnvelope("ninguem@id.test")))
                    .andExpect(status().isNoContent());

            assertThat(passwordResetTokenRepository.findAll()).isEmpty();
        }
    }
}
