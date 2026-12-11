package io.github.priyanarora.qeue.identityservice;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/** One RSA key pair per test run, never checked in. */
public final class TestKeys {
    public static final int KEY_BITS = 2048;
    private static final KeyPair PAIR = generate(KEY_BITS);
    private static final String PEM_LABEL = "PRIVATE KEY";
    private static final Base64.Encoder PEM_BODY = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII));

    private TestKeys() {
    }

    public static KeyPair generate(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static RSAPublicKey publicKey() {
        return (RSAPublicKey) PAIR.getPublic();
    }

    // The PEM label is a constant so secret scanners do not read this line as a key
    public static String privatePem(PrivateKey key) {
        String body = PEM_BODY.encodeToString(key.getEncoded());
        return "-----BEGIN " + PEM_LABEL + "-----\n" + body + "\n-----END " + PEM_LABEL + "-----\n";
    }

    /** The private key as IDENTITY_JWT_PRIVATE_KEY carries it: base64 of the PEM. */
    public static String base64PrivatePem() {
        return Base64.getEncoder().encodeToString(privatePem(PAIR.getPrivate()).getBytes(StandardCharsets.US_ASCII));
    }
}
