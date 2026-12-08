package controller.util;

public final class PasswordPolicy {
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    private PasswordPolicy() { }

    public static boolean isValid(String password) {
        if (password == null) return false;
        int count = password.codePointCount(0, password.length());
        return count >= MIN_LENGTH && count <= MAX_LENGTH;
    }
}
