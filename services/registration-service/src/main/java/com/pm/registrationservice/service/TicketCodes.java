package com.pm.registrationservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

/** Derives a registration's ticket code and the hash stored for check-in (TIX-1, TIX-2). */
@Component
public class TicketCodes {
    private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    private static final int CODE_BYTES = 10; // 80 bits, exactly 16 base32 characters

    private final SecretKeySpec key;

    public TicketCodes(@Value("${qeue.ticket.secret}") String secret) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("REGISTRATION_TICKET_SECRET must be at least 32 bytes");
        }
        this.key = new SecretKeySpec(secretBytes, "HmacSHA256");
    }

    public String codeFor(UUID registrationId) {
        byte[] mac = hmac(registrationId.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder code = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (int i = 0; i < CODE_BYTES; i++) {
            buffer = (buffer << 8) | (mac[i] & 0xFF);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                code.append(BASE32[(buffer >>> bits) & 31]);
            }
        }
        return code.toString();
    }

    public String hash(String ticketCode) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(ticketCode.trim().toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Unable to hash ticket code", ex);
        }
    }

    private byte[] hmac(byte[] input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(input);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Unable to derive ticket code", ex);
        }
    }
}
