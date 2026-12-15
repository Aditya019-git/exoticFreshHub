package com.exoticfresh.identity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * Lightweight HMAC-SHA256 JWT session service with 30-day HttpOnly cookie persistence.
 */
@Service
public class JwtTokenService {

    public static final String COOKIE_NAME = "ef_session";

    private final ObjectMapper objectMapper;
    private final byte[] secretBytes;
    private final long sessionDays;
    private final boolean cookieSecure;

    public JwtTokenService(ObjectMapper objectMapper,
                           @Value("${exoticfresh.auth.jwt-secret}") String secret,
                           @Value("${exoticfresh.auth.session-days:30}") long sessionDays,
                           @Value("${exoticfresh.auth.cookie-secure:false}") boolean cookieSecure) {
        this.objectMapper = objectMapper;
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.sessionDays = sessionDays;
        this.cookieSecure = cookieSecure;
    }

    public String createToken(AppUser user) {
        try {
            long nowSec = Instant.now().getEpochSecond();
            long expSec = Instant.now().plus(Duration.ofDays(sessionDays)).getEpochSecond();

            String header = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            Map<String, Object> payloadMap = Map.of(
                    "sub", String.valueOf(user.getId()),
                    "phone", user.getPhone(),
                    "role", user.getRole().name(),
                    "iat", nowSec,
                    "exp", expSec
            );
            String payload = base64Url(objectMapper.writeValueAsBytes(payloadMap));
            String signingInput = header + "." + payload;
            String signature = base64Url(hmacSha256(signingInput));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to create session token", ex);
        }
    }

    public Optional<Long> parseValidUserId(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return Optional.empty();

            String signingInput = parts[0] + "." + parts[1];
            byte[] expectedSig = hmacSha256(signingInput);
            byte[] providedSig = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, providedSig)) {
                return Optional.empty();
            }

            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            long exp = ((Number) claims.get("exp")).longValue();
            if (Instant.now().getEpochSecond() > exp) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(String.valueOf(claims.get("sub"))));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public void attachSessionCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofDays(sessionDays))
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }

    public void clearSessionCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }

    public Optional<String> extractTokenFromRequest(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return Optional.of(authHeader.substring(7).trim());
        }
        if (request.getCookies() != null) {
            for (Cookie c : request.getCookies()) {
                if (COOKIE_NAME.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                    return Optional.of(c.getValue());
                }
            }
        }
        return Optional.empty();
    }

    private byte[] hmacSha256(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    private String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
