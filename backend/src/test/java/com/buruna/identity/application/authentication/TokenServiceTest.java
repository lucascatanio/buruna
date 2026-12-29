package com.buruna.identity.application.authentication;

import com.buruna.identity.domain.InvalidTokenException;
import com.buruna.identity.domain.RefreshToken;
import com.buruna.identity.domain.User;
import com.buruna.identity.persistence.RefreshTokenRepository;
import com.buruna.shared.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    private static final String RAW_TOKEN = "refresh-token-em-claro";

    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock AppProperties appProperties;

    @Test
    void shouldRejectRotation_whenTokenWasDeletedAfterLookup() {
        // Arrange: a busca acha o token, mas um logout ou outro refresh o apaga antes do DELETE.
        when(appProperties.jwt()).thenReturn(new AppProperties.JwtProperties("s".repeat(64), 900, 604_800));
        String tokenHash = TokenHash.sha256Hex(RAW_TOKEN);
        RefreshToken existing = new RefreshToken();
        existing.setToken(tokenHash);
        existing.setUser(mock(User.class));
        existing.setExpiresAt(OffsetDateTime.now().plusDays(1));
        when(refreshTokenRepository.findByToken(tokenHash)).thenReturn(Optional.of(existing));
        when(refreshTokenRepository.deleteByToken(tokenHash)).thenReturn(0);
        TokenService tokenService = new TokenService(refreshTokenRepository, appProperties);

        // Act + Assert
        assertThatThrownBy(() -> tokenService.validateAndRotateRefreshToken(RAW_TOKEN))
                .isInstanceOf(InvalidTokenException.class);
        verify(refreshTokenRepository, never()).save(any());
    }
}
