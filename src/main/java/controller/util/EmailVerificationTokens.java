package controller.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;

public final class EmailVerificationTokens {
    public static final long LIFETIME_SECONDS = 10 * 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    private EmailVerificationTokens() { }

    public static String generate() {
        return String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    }

    public static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);

            for (byte value : digest) result.append(String.format("%02x", value));
            return result.toString();
            
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    public static Instant expiresAt() {
        return Instant.now().plusSeconds(LIFETIME_SECONDS);
    }
}
