package shrinejar.roomscanner_apigateway.filter.token;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEObject;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.DirectDecrypter;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import shrinejar.roomscanner_apigateway.config.TokenProperties;

/** Opens the access tokens made by the Account Service: a signed token inside an encrypted one. */
@Component
@EnableConfigurationProperties(TokenProperties.class)
public class AccessTokenReader {

    private static final String ISSUER = "roomscanner-pp-account";

    private final DirectDecrypter decrypter;
    private final ECDSAVerifier verifier;

    // The keys are read once, so a missing or wrong key stops the gateway at startup
    AccessTokenReader(TokenProperties tokenProperties) {
        this.decrypter = createDecrypter(tokenProperties.encryptionKey());
        this.verifier = createVerifier(tokenProperties.verifyKey());
    }

    /** Takes the value of an Authorization header. Empty when it holds no good token. */
    public Optional<AccessToken> readBearerToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return Optional.empty();
        }
        return readAccessToken(authorization.substring("Bearer ".length()));
    }

    /** Empty when the token is not one of Account's, was changed, or has expired. */
    public Optional<AccessToken> readAccessToken(String token) {
        try {
            // 1. Decrypt
            JWEObject encrypted = JWEObject.parse(token);
            encrypted.decrypt(decrypter);

            // 2. Check that Account signed what is inside
            SignedJWT signed = encrypted.getPayload().toSignedJWT();
            if (signed == null || !signed.verify(verifier)) {
                return Optional.empty();
            }

            // 3. Check the contents
            JWTClaimsSet claims = signed.getJWTClaimsSet();
            Date expiry = claims.getExpirationTime();
            if (!ISSUER.equals(claims.getIssuer()) || expiry == null || !expiry.toInstant().isAfter(Instant.now())
                    || claims.getSubject() == null || claims.getJWTID() == null) {
                return Optional.empty();
            }
            return Optional.of(new AccessToken(claims.getJWTID(), claims.getSubject(), expiry.toInstant()));
        } catch (ParseException | JOSEException e) {
            return Optional.empty();
        }
    }

    private static DirectDecrypter createDecrypter(String encryptionKey) {
        String advice = "AUTH_ENCRYPTION_KEY must be 32 random bytes in Base64";
        try {
            byte[] key = Base64.getDecoder().decode(encryptionKey);
            if (key.length != 32) {
                throw new IllegalStateException(advice);
            }
            return new DirectDecrypter(key);
        } catch (IllegalArgumentException | JOSEException e) {
            throw new IllegalStateException(advice, e);
        }
    }

    private static ECDSAVerifier createVerifier(String verifyKey) {
        String advice = "AUTH_VERIFY_KEY must be an EC P-256 public key (X.509) in Base64";
        try {
            byte[] bytes = Base64.getDecoder().decode(verifyKey);
            ECPublicKey key = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(bytes));
            ECDSAVerifier verifier = new ECDSAVerifier(key);
            if (!verifier.supportedJWSAlgorithms().contains(JWSAlgorithm.ES256)) {
                throw new IllegalStateException(advice);
            }
            return verifier;
        } catch (IllegalArgumentException | GeneralSecurityException | JOSEException e) {
            throw new IllegalStateException(advice, e);
        }
    }
}
