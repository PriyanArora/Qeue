package io.github.priyanarora.qeue.gatewayservice;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

/** The identity key pair for one test run, never checked in. */
final class TestKeys {
    static final KeyPair PAIR = generate();
    private static final int KEY_BITS = 2048;
    private static final Base64.Encoder PEM_BODY = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII));

    private TestKeys() {
    }

    static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_BITS);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String publicPem() {
        String body = PEM_BODY.encodeToString(PAIR.getPublic().getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n";
    }

    /** The public key as IDENTITY_JWT_PUBLIC_KEY carries it: base64 of the PEM. */
    static String base64PublicPem() {
        return Base64.getEncoder().encodeToString(publicPem().getBytes(StandardCharsets.US_ASCII));
    }
}
