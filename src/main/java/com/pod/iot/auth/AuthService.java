package com.pod.iot.auth;

import com.pod.iot.auth.AuthDtos.TokenResponse;
import com.pod.iot.auth.AuthDtos.UserResponse;
import com.pod.iot.common.ApiException;
import com.pod.iot.config.AppProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    /** BCrypt only reads the first 72 bytes, so longer passwords are refused instead of silently cut. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final AppProperties properties;
    private final Clock clock;
    private final String dummyHash;

    AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder tokens, AppProperties properties, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwords.encode("not-a-real-password");
    }

    /** Self registration only ever creates a VIEWER. */
    UserResponse register(String email, String password) {
        if (!properties.auth().registrationEnabled()) {
            throw ApiException.forbidden("Registration is disabled");
        }
        return create(email, password, Role.VIEWER)
                .orElseThrow(() -> ApiException.conflict("EMAIL_TAKEN", "A user with this email already exists"));
    }

    Optional<UserResponse> create(String email, String password, Role role) {
        if (tooLong(password)) {
            throw ApiException.validation("password", "must be at most 72 bytes");
        }
        String normalised = normalise(email);
        return users.insertIfAbsent(normalised, passwords.encode(password), role)
                .map(id -> new UserResponse(id, normalised, role));
    }

    TokenResponse login(String email, String password) {
        Optional<User> user = users.findByEmail(normalise(email));
        // Always do one BCrypt check so response time does not reveal which emails exist.
        String hash = user.map(User::passwordHash).orElse(dummyHash);
        boolean matches = !tooLong(password) && passwords.matches(password, hash);
        if (user.isEmpty() || !matches) {
            throw ApiException.unauthorized("Invalid email or password");
        }
        return issueToken(user.get());
    }

    private TokenResponse issueToken(User user) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.jwt().issuer())
                .subject(String.valueOf(user.id()))
                .issuedAt(now)
                .expiresAt(now.plus(properties.jwt().ttl()))
                .claim("role", user.role().name())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = tokens.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new TokenResponse(token, "Bearer", properties.jwt().ttl().toSeconds());
    }

    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
