package shrinejar.roomscanner_accountservice.auth.lib;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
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
import shrinejar.roomscanner_accountservice.shared.enums.Role;

@Component
@EnableConfigurationProperties(TokenProperties.class)
public class AccessTokenIssuer {

    private static final String ISSUER = "roomscanner-pp-account";

    private final TokenProperties tokenProperties;
    private final ECDSASigner signer;
    private final DirectEncrypter encrypter;

    // The keys are read once, so a missing or wrong key stops the service at startup
    AccessTokenIssuer(TokenProperties tokenProperties) {
        this.tokenProperties = tokenProperties;
        this.signer = createSigner(tokenProperties.signingKey());
        this.encrypter = createEncrypter(tokenProperties.encryptionKey());
    }

    // Pass a null Google subject for a password login; the claim is then left out
    public String issue(UUID accountId, String email, String googleSubject) {
        // Fill in the token
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(accountId.toString())
            .claim("role", Role.USER.name())
            .claim("email", email)
            .claim("googleSubject", googleSubject)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(tokenProperties.accessLifetime())))
            .jwtID(UUID.randomUUID().toString())   // what logout will revoke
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
