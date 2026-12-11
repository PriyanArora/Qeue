package io.github.priyanarora.qeue.identityservice.token;

import io.github.priyanarora.qeue.identityservice.user.User;

import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Signs the access token, the only place in Qeue that can. */
// shortcut: one static key, so rotating it logs everyone out, serve a JWKS with kid when rotation needs overlap
@Component
public class TokenIssuer {
    private static final String EMAIL_CLAIM = "email";
    private static final String NAME_CLAIM = "name";
    private static final String ROLE_CLAIM = "role";
    private static final int MIN_KEY_BITS = 2048;

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    public TokenIssuer(JwtProperties properties, Clock clock) throws IOException, GeneralSecurityException {
        RSAPrivateCrtKey privateKey = readPrivateKey(properties);

        if (privateKey.getModulus().bitLength() < MIN_KEY_BITS) {
            throw new IllegalArgumentException("IDENTITY_JWT_PRIVATE_KEY must be an RSA key of at least 2048 bits");
        }

        // The public half comes from the private key, so the pair cannot mismatch
        RSAPublicKeySpec publicSpec = new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent());
        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(publicSpec);
        this.encoder = NimbusJwtEncoder.withKeyPair(publicKey, privateKey).build();
        this.properties = properties;
        this.clock = clock;
    }

    public Jwt issue(User user) {
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(user.getId().toString())
                .claim(EMAIL_CLAIM, user.getEmail())
                .claim(NAME_CLAIM, user.getDisplayName())
                .claim(ROLE_CLAIM, user.getRole().name())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(properties.expirationMinutes(), ChronoUnit.MINUTES))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }

    private static RSAPrivateCrtKey readPrivateKey(JwtProperties properties) throws IOException {
        try (InputStream pem = properties.privateKeyLocation().getInputStream()) {
            return (RSAPrivateCrtKey) RsaKeyConverters.pkcs8().convert(pem);
        }
    }
}
