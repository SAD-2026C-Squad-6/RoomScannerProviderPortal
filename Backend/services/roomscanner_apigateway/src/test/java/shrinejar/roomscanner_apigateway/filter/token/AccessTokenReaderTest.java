package shrinejar.roomscanner_apigateway.filter.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;

import com.nimbusds.jose.EncryptionMethod;
import com.nimbusds.jose.JWEAlgorithm;
import com.nimbusds.jose.JWEHeader;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.DirectEncrypter;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_apigateway.config.TokenProperties;

class AccessTokenReaderTest {

    private final KeyPair accountKeys = generateKeys();
    private final byte[] encryptionKey = new byte[32];
    private final AccessTokenReader reader = new AccessTokenReader(
            new TokenProperties(encode(encryptionKey), encode(accountKeys.getPublic().getEncoded())));

    @Test
    void readsAGenuineToken() throws Exception {
        Instant expiry = Instant.now().plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        AccessToken token = reader.readAccessToken(issueToken(buildClaims().expirationTime(Date.from(expiry)))).orElseThrow();
        assertEquals("token-1", token.id());
        assertEquals("account-1", token.accountId());
        assertEquals(expiry, token.expiresAt());
    }

    @Test
    void readsOnlyABearerHeader() throws Exception {
        String token = issueToken(buildClaims());
        assertTrue(reader.readBearerToken("Bearer " + token).isPresent());
        assertTrue(reader.readBearerToken(token).isEmpty());
        assertTrue(reader.readBearerToken("Basic " + token).isEmpty());
        assertTrue(reader.readBearerToken("Bearer ").isEmpty());
        assertTrue(reader.readBearerToken(null).isEmpty());
    }

    @Test
    void refusesBadContents() throws Exception {
        assertRefused(issueToken(buildClaims().expirationTime(Date.from(Instant.now().minusSeconds(1)))));
        assertRefused(issueToken(buildClaims().expirationTime(null)));
        assertRefused(issueToken(buildClaims().issuer("someone-else")));
        assertRefused(issueToken(buildClaims().subject(null)));
        assertRefused(issueToken(buildClaims().jwtID(null)));
    }

    @Test
    void refusesWrongKeysAndShapes() throws Exception {
        JWTClaimsSet claims = buildClaims().build();
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;

        assertRefused(encrypt(sign(claims, generateKeys()).serialize(), encryptionKey));    // not Account's signature
        assertRefused(encrypt(sign(claims, accountKeys).serialize(), otherKey));            // another encryption key
        assertRefused(sign(claims, accountKeys).serialize());                               // signed, not encrypted
        assertRefused(encrypt(new PlainJWT(claims).serialize(), encryptionKey));            // no signature inside

        SignedJWT hmac = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);          // the public key as a password
        hmac.sign(new MACSigner(accountKeys.getPublic().getEncoded()));
        assertRefused(encrypt(hmac.serialize(), encryptionKey));

        String genuine = issueToken(buildClaims());
        int i = genuine.length() - 30;
        assertRefused(genuine.substring(0, i) + (genuine.charAt(i) == 'A' ? 'B' : 'A') + genuine.substring(i + 1));
        assertRefused("");
        assertRefused("not-a-token");
        assertRefused("a.b.c.d.e");
    }

    @Test
    void wrongKeysStopTheGatewayAtStartup() {
        String verifyKey = encode(accountKeys.getPublic().getEncoded());
        assertStops("", verifyKey, "AUTH_ENCRYPTION_KEY");
        assertStops(encode(new byte[16]), verifyKey, "AUTH_ENCRYPTION_KEY");
        assertStops(encode(encryptionKey), "", "AUTH_VERIFY_KEY");
        assertStops(encode(encryptionKey), encode(accountKeys.getPrivate().getEncoded()), "AUTH_VERIFY_KEY");
    }

    private void assertStops(String encryption, String verify, String named) {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new AccessTokenReader(new TokenProperties(encryption, verify)));
        assertTrue(e.getMessage().startsWith(named), e.getMessage());
    }

    private void assertRefused(String token) {
        assertTrue(reader.readAccessToken(token).isEmpty(), token);
    }

    private JWTClaimsSet.Builder buildClaims() {
        return new JWTClaimsSet.Builder().issuer("roomscanner-pp-account").subject("account-1").jwtID("token-1")
                .expirationTime(Date.from(Instant.now().plusSeconds(60)));
    }

    private String issueToken(JWTClaimsSet.Builder claims) throws Exception {
        return encrypt(sign(claims.build(), accountKeys).serialize(), encryptionKey);
    }

    private static SignedJWT sign(JWTClaimsSet claims, KeyPair keys) throws Exception {
        SignedJWT signed = new SignedJWT(new JWSHeader(JWSAlgorithm.ES256), claims);
        signed.sign(new ECDSASigner((ECPrivateKey) keys.getPrivate()));
        return signed;
    }

    private static String encrypt(String inner, byte[] key) throws Exception {
        JWEObject encrypted = new JWEObject(
                new JWEHeader.Builder(JWEAlgorithm.DIR, EncryptionMethod.A256GCM).contentType("JWT").build(),
                new Payload(inner));
        encrypted.encrypt(new DirectEncrypter(key));
        return encrypted.serialize();
    }

    private static KeyPair generateKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
