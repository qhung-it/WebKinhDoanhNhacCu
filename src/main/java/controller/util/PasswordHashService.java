package controller.util;

import de.mkammerer.argon2.Argon2;
import de.mkammerer.argon2.Argon2Factory;

public final class PasswordHashService {
    private static final int ITERATIONS = 3;
    private static final int MEMORY_KIB = 65_536;
    private static final int PARALLELISM = 1;
    private static final String ARGON2ID_PREFIX = "$argon2id$";

    private PasswordHashService() {}

    public static String hash(String password) {
        char[] chars = password.toCharArray();
        Argon2 argon2 = Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id);
        try {
            return argon2.hash(ITERATIONS, MEMORY_KIB, PARALLELISM, chars);
        } finally {
            argon2.wipeArray(chars);
        }
    }

    public static boolean isHash(String value) {
        return value != null && value.startsWith(ARGON2ID_PREFIX);
    }

    public static boolean verify(String storedValue, String password) {
        if (storedValue == null || password == null || !isHash(storedValue)) {
            return false;
        }

        char[] chars = password.toCharArray();
        Argon2 argon2 = Argon2Factory.create(Argon2Factory.Argon2Types.ARGON2id);
        try {
            return argon2.verify(storedValue, chars);
        } finally {
            argon2.wipeArray(chars);
        }
    }
}
