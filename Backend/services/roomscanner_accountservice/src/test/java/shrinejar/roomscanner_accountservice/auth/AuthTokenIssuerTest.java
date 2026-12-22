package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.crypto.DirectDecrypter;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import shrinejar.roomscanner_accountservice.auth.config.TokenProperties;
import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import shrinejar.roomscanner_accountservice.auth.dto.RefreshSession;

/** Access tokens are opened the way the API Gateway will: decrypt with the shared key, then check the signature. Redis is faked. */
class AuthTokenIssuerTest {

    private static final KeyPair KEYS = keyPair("secp256r1");
    private static final byte[] SECRET = randomBytes(32);
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    private final AuthTokenCache cache = mock(AuthTokenCache.class);
    private final AuthTokenIssuer issuer = issuerWith(base64(KEYS.getPrivate().getEncoded()), base64(SECRET));

    @Test
    void tokenNamesTheAccountAndExpires() throws Exception {
        JWTClaimsSet claims = open(issuer.issueAccessToken(ACCOUNT_ID, "sub-lan"));

        assertThat(claims.getSubject()).isEqualTo(ACCOUNT_ID.toString());
        assertThat(claims.getStringClaim("role")).isEqualTo("USER");
        assertThat(claims.getStringClaim("googleSubject")).isEqualTo("sub-lan");
        assertThat(claims.getIssuer()).isEqualTo("roomscanner-pp-account");
        assertThat(claims.getExpirationTime().toInstant())
            .isEqualTo(claims.getIssueTime().toInstant().plus(LIFETIME))
            .isAfter(Instant.now());
    }

    // The email could go stale once it can be changed, so the token does not carry it
    @Test
    void tokenCarriesNoEmail() throws Exception {
        assertThat(open(issuer.issueAccessToken(ACCOUNT_ID, "sub-lan")).getClaims()).doesNotContainKey("email");
    }

    @Test
    void passwordLoginTokenHasNoGoogleSubject() throws Exception {
        assertThat(open(issuer.issueAccessToken(ACCOUNT_ID, null)).getClaims()).doesNotContainKey("googleSubject");
    }

    // The API Gateway revokes one token by its ID at sign-out, so two tokens must never share one
    @Test
    void everyTokenHasItsOwnId() throws Exception {
        String first = open(issuer.issueAccessToken(ACCOUNT_ID, null)).getJWTID();
        String second = open(issuer.issueAccessToken(ACCOUNT_ID, null)).getJWTID();

        assertThat(first).isNotBlank().isNotEqualTo(second);
    }

    @Test
    void tokenIsUselessWithOtherKeys() throws Exception {
        String token = issuer.issueAccessToken(ACCOUNT_ID, "sub-lan");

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

    // ---------- refresh tokens ----------

    @Test
    void refreshTokenIsStoredForSevenDaysOnlyAsAHash() {
        RefreshSession session = new RefreshSession(ACCOUNT_ID, "sub-lan");

        String token = issuer.issueRefreshToken(session);

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(cache).saveRefreshSession(hash.capture(), eq(session), eq(Duration.ofDays(7)));
        assertThat(token).hasSize(43);
        assertThat(hash.getValue()).matches("[0-9a-f]{64}");
    }

    @Test
    void everyRefreshTokenIsDifferent() {
        RefreshSession session = new RefreshSession(ACCOUNT_ID, null);

        assertThat(issuer.issueRefreshToken(session)).isNotEqualTo(issuer.issueRefreshToken(session));
    }

    // The expected value is SHA-256("abc"), so a change of hash (which would log everyone out) is noticed
    @Test
    void theSessionIsFoundAndRedeemedByTheTokensHash() {
        RefreshSession session = new RefreshSession(ACCOUNT_ID, "sub-lan");
        when(cache.findRefreshSession("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")).thenReturn(Optional.of(session));
        when(cache.takeRefreshSession("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")).thenReturn(Optional.of(session));

        assertThat(issuer.findRefreshSession("abc")).contains(session);
        assertThat(issuer.redeemRefreshToken("abc")).contains(session);
    }

    @Test
    void anIssuedRefreshTokenIsRedeemedUnderTheSameHash() {
        String token = issuer.issueRefreshToken(new RefreshSession(ACCOUNT_ID, null));
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(cache).saveRefreshSession(hash.capture(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        issuer.redeemRefreshToken(token);

        verify(cache).takeRefreshSession(hash.getValue());
    }

    @Test
    void revokingARefreshTokenDeletesItsSession() {
        String token = issuer.issueRefreshToken(new RefreshSession(ACCOUNT_ID, null));
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(cache).saveRefreshSession(hash.capture(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        issuer.revokeRefreshToken(token);

        verify(cache).deleteRefreshSession(hash.getValue());
    }

    // ---------- registration tokens ----------

    @Test
    void anActivationTokenIsStoredOnlyAsAHashAndFoundByIt() {
        String token = issuer.issueActivationToken(ACCOUNT_ID, Duration.ofHours(24));

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(cache).saveActivation(hash.capture(), eq(ACCOUNT_ID), eq(Duration.ofHours(24)));
        assertThat(hash.getValue()).matches("[0-9a-f]{64}");

        when(cache.findActivation(hash.getValue())).thenReturn(Optional.of(ACCOUNT_ID));
        assertThat(issuer.findAccountToActivate(token)).contains(ACCOUNT_ID);
    }

    @Test
    void registrationTokenIsStoredForTenMinutes() {
        GoogleIdentity identity = new GoogleIdentity("sub-lan", "lan@gmail.com");

        String token = issuer.issueRegistrationToken(identity);

        assertThat(token).hasSize(43);
        verify(cache).saveSignUp(token, identity, Duration.ofMinutes(10));
    }

    @Test
    void everyRegistrationTokenIsDifferent() {
        GoogleIdentity identity = new GoogleIdentity("sub-lan", "lan@gmail.com");

        assertThat(issuer.issueRegistrationToken(identity)).isNotEqualTo(issuer.issueRegistrationToken(identity));
    }

    // ---------- helpers ----------

    private AuthTokenIssuer issuerWith(String signingKey, String encryptionKey) {
        return new AuthTokenIssuer(new TokenProperties(signingKey, encryptionKey, LIFETIME), cache);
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
