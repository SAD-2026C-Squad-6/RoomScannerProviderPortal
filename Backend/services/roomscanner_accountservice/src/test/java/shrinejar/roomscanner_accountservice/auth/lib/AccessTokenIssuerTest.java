package shrinejar.roomscanner_accountservice.auth.lib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.crypto.DirectDecrypter;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import shrinejar.roomscanner_accountservice.auth.config.TokenProperties;

/** Opens the tokens the way the API Gateway will: decrypt with the shared key, then check the signature. */
class AccessTokenIssuerTest {

    private static final KeyPair KEYS = keyPair("secp256r1");
    private static final byte[] SECRET = randomBytes(32);
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    private final AccessTokenIssuer issuer = issuerWith(base64(KEYS.getPrivate().getEncoded()), base64(SECRET));

    @Test
    void tokenNamesTheAccountAndExpires() throws Exception {
        JWTClaimsSet claims = open(issuer.issue(ACCOUNT_ID, "lan@gmail.com", "sub-lan"));

        assertThat(claims.getSubject()).isEqualTo(ACCOUNT_ID.toString());
        assertThat(claims.getStringClaim("role")).isEqualTo("USER");
        assertThat(claims.getStringClaim("email")).isEqualTo("lan@gmail.com");
        assertThat(claims.getStringClaim("googleSubject")).isEqualTo("sub-lan");
        assertThat(claims.getIssuer()).isEqualTo("roomscanner-pp-account");
        assertThat(claims.getExpirationTime().toInstant())
            .isEqualTo(claims.getIssueTime().toInstant().plus(LIFETIME))
            .isAfter(Instant.now());
    }

    @Test
    void passwordLoginTokenHasNoGoogleSubject() throws Exception {
        assertThat(open(issuer.issue(ACCOUNT_ID, "lan@gmail.com", null)).getClaims()).doesNotContainKey("googleSubject");
    }

    // Logout will revoke one token by its ID, so two tokens must never share one
    @Test
    void everyTokenHasItsOwnId() throws Exception {
        String first = open(issuer.issue(ACCOUNT_ID, "lan@gmail.com", null)).getJWTID();
        String second = open(issuer.issue(ACCOUNT_ID, "lan@gmail.com", null)).getJWTID();

        assertThat(first).isNotBlank().isNotEqualTo(second);
    }

    @Test
    void tokenIsUselessWithOtherKeys() throws Exception {
        String token = issuer.issue(ACCOUNT_ID, "lan@gmail.com", "sub-lan");

        // Cannot be read without the encryption key
        JWEObject unread = JWEObject.parse(token);
        assertThatThrownBy(() -> unread.decrypt(new DirectDecrypter(randomBytes(32)))).isInstanceOf(JOSEException.class);

        // And the signature only matches our own key pair
        ECPublicKey someoneElses = (ECPublicKey) keyPair("secp256r1").getPublic();
        assertThat(decrypt(token).verify(new ECDSAVerifier(someoneElses))).isFalse();
    }

    @ParameterizedTest
    @MethodSource("badSigningKeys")
    void badSigningKeyStopsTheStartup(String signingKey) {
        assertThatThrownBy(() -> issuerWith(signingKey, base64(SECRET)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("AUTH_SIGNING_KEY");
    }

    static Stream<String> badSigningKeys() {
        String otherCurve = base64(keyPair("secp384r1").getPrivate().getEncoded());
        return Stream.of("", "not base64!", base64(randomBytes(40)), otherCurve);
    }

    @ParameterizedTest
    @MethodSource("badEncryptionKeys")
    void badEncryptionKeyStopsTheStartup(String encryptionKey) {
        assertThatThrownBy(() -> issuerWith(base64(KEYS.getPrivate().getEncoded()), encryptionKey))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("AUTH_ENCRYPTION_KEY");
    }

    static Stream<String> badEncryptionKeys() {
        return Stream.of("", "not base64!", base64(randomBytes(16)));
    }

    // ---------- helpers ----------

    private static AccessTokenIssuer issuerWith(String signingKey, String encryptionKey) {
        return new AccessTokenIssuer(new TokenProperties(signingKey, encryptionKey, LIFETIME));
    }

    private static SignedJWT decrypt(String token) throws ParseException, JOSEException {
        JWEObject encrypted = JWEObject.parse(token);
        encrypted.decrypt(new DirectDecrypter(SECRET));
        return encrypted.getPayload().toSignedJWT();
    }

    // Decrypts, checks the signature and returns what the token says
    private static JWTClaimsSet open(String token) throws ParseException, JOSEException {
        SignedJWT signed = decrypt(token);
        assertThat(signed.verify(new ECDSAVerifier((ECPublicKey) KEYS.getPublic()))).isTrue();
        return signed.getJWTClaimsSet();
    }

    private static KeyPair keyPair(String curve) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(curve));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
