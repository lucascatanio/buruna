package com.buruna.identity.application.authentication;

import com.buruna.identity.domain.RefreshToken;
import com.buruna.identity.domain.InvalidTokenException;
import com.buruna.identity.persistence.RefreshTokenRepository;
import com.buruna.shared.config.AppProperties;
import com.buruna.identity.domain.User;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKey;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Service
public class TokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final RefreshTokenRepository refreshTokenRepository;
    private final AppProperties appProperties;
    private final SecretKey secretKey;

    public TokenService(RefreshTokenRepository refreshTokenRepository, AppProperties appProperties) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.appProperties = appProperties;
        this.secretKey = Keys.hmacShaKeyFor(appProperties.jwt().secret().getBytes());
    }

    public String generateAccessToken(User user) {
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .claim("typ", "access")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + appProperties.jwt().expiration() * 1000))
                .signWith(secretKey)
                .compact();
    }

    public String generateTempToken(User user) {
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("purpose", "2fa")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 5 * 60 * 1000))
                .signWith(secretKey)
                .compact();
    }

    public UUID validateTempTokenAndGetUserId(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!"2fa".equals(claims.get("purpose", String.class))) {
                throw new InvalidTokenException();
            }
            return UUID.fromString(claims.getSubject());
        } catch (JwtException e) {
            throw new InvalidTokenException();
        }
    }

    /** Token de refresh em claro emitido para o chamador (cookie), nunca persistido como tal. */
    public record IssuedRefreshToken(String rawToken, User user) {
    }

    @Transactional
    public IssuedRefreshToken createRefreshToken(User user) {
        refreshTokenRepository.deleteByUserId(user.getId());

        String rawToken = generateSecureToken();
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setToken(TokenHash.sha256Hex(rawToken));
        refreshToken.setUser(user);
        refreshToken.setExpiresAt(OffsetDateTime.now().plusSeconds(appProperties.jwt().refreshTokenExpiration()));

        refreshTokenRepository.save(refreshToken);
        return new IssuedRefreshToken(rawToken, user);
    }

    public UUID validateAccessTokenAndGetUserId(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!"access".equals(claims.get("typ", String.class))) {
                throw new InvalidTokenException();
            }
            return UUID.fromString(claims.getSubject());
        } catch (JwtException e) {
            throw new InvalidTokenException();
        }
    }

    @Transactional
    public IssuedRefreshToken validateAndRotateRefreshToken(String rawToken) {
        String tokenHash = TokenHash.sha256Hex(rawToken);
        RefreshToken existing = refreshTokenRepository.findByToken(tokenHash)
                .orElseThrow(InvalidTokenException::new);

        if (existing.getExpiresAt().isBefore(OffsetDateTime.now())) {
            refreshTokenRepository.deleteByToken(tokenHash);
            throw new InvalidTokenException();
        }

        User user = existing.getUser();
        // Um logout ou outro refresh pode ter apagado o token depois da busca: quem
        // apagou primeiro vence, e este pedido não ganha um token novo.
        if (refreshTokenRepository.deleteByToken(tokenHash) == 0) {
            throw new InvalidTokenException();
        }

        String newRawToken = generateSecureToken();
        RefreshToken rotated = new RefreshToken();
        rotated.setToken(TokenHash.sha256Hex(newRawToken));
        rotated.setUser(user);
        rotated.setExpiresAt(OffsetDateTime.now().plusSeconds(appProperties.jwt().refreshTokenExpiration()));

        refreshTokenRepository.save(rotated);
        return new IssuedRefreshToken(newRawToken, user);
    }

    @Transactional
    public void deleteRefreshToken(String rawToken) {
        refreshTokenRepository.deleteByToken(TokenHash.sha256Hex(rawToken));
    }

    @Transactional
    public void deleteAllUserTokens(UUID userId) {
        refreshTokenRepository.deleteByUserId(userId);
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return BASE64_ENCODER.encodeToString(bytes);
    }
}
