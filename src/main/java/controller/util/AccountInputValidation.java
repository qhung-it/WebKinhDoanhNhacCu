package controller.util;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import java.net.IDN;
import java.util.Locale;

public final class AccountInputValidation {
    public static final int MAX_FULL_NAME_LENGTH = 40;
    public static final int MAX_EMAIL_LENGTH = 254;

    private AccountInputValidation() { }

    public static boolean isValidFullName(String value) {
        if (value == null) return false;

        String name = value.trim();
        int length = name.codePointCount(0, name.length());

        if (length < 2 || length > MAX_FULL_NAME_LENGTH) return false;
        return name.codePoints().noneMatch(Character::isISOControl);
    }

    public static String normalizeEmail(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String value) {
        if (value == null) return false;
        String email = value.trim();
        if (email.isEmpty() || email.length() > MAX_EMAIL_LENGTH || !email.equals(value.trim())) return false;

        int at = email.indexOf('@');
        if (at < 1 || at != email.lastIndexOf('@') || at > 64 || at == email.length() - 1) return false;
        String local = email.substring(0, at);
        String domain = email.substring(at + 1);

        if (local.startsWith(".") || local.endsWith(".") || local.contains("..")
                || domain.startsWith(".") || domain.endsWith(".") || domain.contains("..")) return false;

        try {
            InternetAddress parsed = new InternetAddress(email, true);
            parsed.validate();

            if (!email.equals(parsed.getAddress())) return false;
            String asciiDomain = IDN.toASCII(domain, IDN.USE_STD3_ASCII_RULES);

            if (asciiDomain.length() > 253) return false;
            String[] labels = asciiDomain.split("\\.", -1);
            
            if (labels.length < 2 || labels[labels.length - 1].length() < 2) return false;

            for (String label : labels) {
                if (label.isEmpty() || label.length() > 63
                        || !label.matches("[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?")) return false;
            }

            return true;
        } catch (AddressException | IllegalArgumentException exception) {
            return false;
        }
    }
}
