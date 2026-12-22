package shrinejar.roomscanner_accountservice.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.EncryptionMethod;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEAlgorithm;
import com.nimbusds.jose.JWEHeader;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.DirectEncrypter;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import shrinejar.roomscanner_accountservice.auth.config.TokenProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

@Component
@EnableConfigurationProperties(TokenProperties.class)
class AuthTokenIssuer {

    private static final String ISSUER = "roomscanner-pp-account";
    private static final Duration SIGN_UP_LIFETIME = Duration.ofMinutes(10);
    static final Duration REFRESH_LIFETIME = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthTokenCache authTokenCache;
    private final TokenProperties tokenProperties;
    private final ECDSASigner signer;
    private final DirectEncrypter encrypter;

    // The keys are read once, so a missing or wrong key stops the service at startup
    AuthTokenIssuer(TokenProperties tokenProperties, AuthTokenCache authTokenCache) {
        this.authTokenCache = authTokenCache;
        this.tokenProperties = tokenProperties;
        this.signer = createSigner(tokenProperties.signingKey());
        this.encrypter = createEncrypter(tokenProperties.encryptionKey());
    }

    // ---------- access tokens ----------

    // Pass a null Google subject for a password login; the claim is then left out
    String issueAccessToken(UUID accountId, String googleSubject) {
        // Fill in the token
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(accountId.toString())
            .claim("role", Role.USER.name())
            .claim("googleSubject", googleSubject)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(tokenProperties.accessLifetime())))
            .jwtID(UUID.randomUUID().toString())   // what the API Gateway revokes at sign-out
            .build();

        try {
            // Sign it
            SignedJWT signed = new SignedJWT(new JWSHeader(JWSAlgorithm.ES256), claims);
            signed.sign(signer);

            // Encrypt the signed token; the "JWT" content type says there is a token inside
            JWEHeader header = new JWEHeader.Builder(JWEAlgorithm.DIR, EncryptionMethod.A256GCM)
                .contentType("JWT")
                .build();
            JWEObject encrypted = new JWEObject(header, new Payload(signed));
            encrypted.encrypt(encrypter);

            return encrypted.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Could not create the access token", e);
        }
    }

    String issueRefreshToken(RefreshSession session) {
        String token = generateToken();
        authTokenCache.saveRefreshSession(hashToken(token), session, REFRESH_LIFETIME);
        return token;
    }

    // Returns the session of a token, which stays usable. Empty when the token is unknown, expired or already used
    Optional<RefreshSession> findRefreshSession(String token) {
        return authTokenCache.findRefreshSession(hashToken(token));
    }

    // Uses up the token and returns its session. Empty when the token is unknown, expired or already used
    Optional<RefreshSession> redeemRefreshToken(String token) {
        return authTokenCache.takeRefreshSession(hashToken(token));
    }

    // Ends the session of a refresh token, so the token cannot be used again
    void revokeRefreshToken(String token) {
        authTokenCache.deleteRefreshSession(hashToken(token));
    }

    // ---------- registration tokens ----------

    // Stores the Google identity under a new registration token and returns that token
    String issueRegistrationToken(GoogleIdentity identity) {
        String token = generateToken();
        authTokenCache.saveSignUp(token, identity, SIGN_UP_LIFETIME);
        return token;
    }

    // ---------- activation tokens ----------

    String issueActivationToken(UUID accountId, Duration lifetime) {
        String token = generateToken();
        authTokenCache.saveActivation(hashToken(token), accountId, lifetime);
        return token;
    }

    // Returns the account a token activates. Empty when the token is unknown or expired
    Optional<UUID> findAccountToActivate(String token) {
        return authTokenCache.findActivation(hashToken(token));
    }

    // ---------- helpers ----------

    private static String generateToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // Only a hash of these tokens goes into Redis, so a copy of Redis holds nothing usable
    private static String hashToken(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // Encryptor and signer
    private static ECDSASigner createSigner(String signingKey) {
        String advice = "AUTH_SIGNING_KEY must be an EC P-256 private key (PKCS#8) in Base64";
        try {
            byte[] bytes = Base64.getDecoder().decode(signingKey);
            ECPrivateKey key = (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(bytes));
            ECDSASigner signer = new ECDSASigner(key);
            if (!signer.supportedJWSAlgorithms().contains(JWSAlgorithm.ES256)) {
                throw new IllegalStateException(advice);
            }
            return signer;
        } catch (IllegalArgumentException | GeneralSecurityException | JOSEException e) {
            throw new IllegalStateException(advice, e);
        }
    }

    private static DirectEncrypter createEncrypter(String encryptionKey) {
        String advice = "AUTH_ENCRYPTION_KEY must be 32 random bytes in Base64";
        try {
            byte[] key = Base64.getDecoder().decode(encryptionKey);
            // A shorter key would be accepted here, but A256GCM cannot use it
            if (key.length != 32) {
                throw new IllegalStateException(advice);
            }
            return new DirectEncrypter(key);
        } catch (IllegalArgumentException | JOSEException e) {
            throw new IllegalStateException(advice, e);
        }
    }
}
