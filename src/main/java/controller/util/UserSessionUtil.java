package controller.util;

import controller.service.impl.UserServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import model.entity.User;

/** Resolves user sessions that store an identifier rather than a full entity. */
public final class UserSessionUtil {
    private static final UserServiceImpl USERS = new UserServiceImpl();

    private UserSessionUtil() { }

    public static User currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return null;

        Object value = session.getAttribute("user");
        if (value == null) value = session.getAttribute("storeUserId");
        String userId = value instanceof User user
                ? user.getUserId()
                : value == null ? null : String.valueOf(value);
        return userId == null || userId.isBlank() ? null : USERS.timUser(userId);
    }
}
