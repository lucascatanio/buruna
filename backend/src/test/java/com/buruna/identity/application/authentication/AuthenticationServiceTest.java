package com.buruna.identity.application.authentication;

import com.buruna.identity.domain.User;
import com.buruna.identity.domain.UserNotActiveException;
import com.buruna.identity.domain.UserStatus;
import com.buruna.identity.persistence.UserRepository;

import com.buruna.shared.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthenticationServiceTest {

    @Mock UserRepository userRepository;
    @Mock TokenService tokenService;
    @Mock TotpService totpService;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AppProperties appProperties;

    @Test
    void shouldCompareAgainstDummyHash_whenEmailDoesNotExist() {
        when(userRepository.findByEmail(anyString())).thenReturn(java.util.Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$dummyHashUsedOnlyForTiming");
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        AuthenticationService service = new AuthenticationService(
                userRepository, tokenService, totpService, passwordEncoder, appProperties);

        assertThatThrownBy(() -> service.login(new LoginRequest("ninguem@buruna.test", "qualquer-senha")))
                .isInstanceOf(BadCredentialsException.class);

        // A correção precisa gastar o mesmo custo de BCrypt de um login real —
        // sem essa chamada, a ausência de e-mail responde mais rápido e vaza a
        // existência da conta.
        verify(passwordEncoder).matches(anyString(), anyString());
    }

    @Test
    void shouldTellAccountIsPending_whenPendingUserLogsIn() {
        assertLoginRefused(UserStatus.PENDING, "Seu cadastro ainda não foi aprovado.");
    }

    @Test
    void shouldTellAccountWasDeactivated_whenInactiveUserLogsIn() {
        assertLoginRefused(UserStatus.INACTIVE, "Sua conta foi desativada.");
    }

    private void assertLoginRefused(UserStatus status, String expectedMessage) {
        User user = mock(User.class);
        when(user.getPasswordHash()).thenReturn("hash");
        when(user.getStatus()).thenReturn(status);
        when(userRepository.findByEmail("conta@buruna.test")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("senha", "hash")).thenReturn(true);

        AuthenticationService service = new AuthenticationService(
                userRepository, tokenService, totpService, passwordEncoder, appProperties);

        assertThatThrownBy(() -> service.login(new LoginRequest("conta@buruna.test", "senha")))
                .isInstanceOf(UserNotActiveException.class)
                .hasMessage(expectedMessage);
    }
}
