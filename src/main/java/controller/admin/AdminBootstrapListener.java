package controller.admin;

import controller.service.impl.UserServiceImpl;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import model.Role;
import model.entity.User;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.logging.Logger;

/** Creates the first administrator only when explicit one-time deployment secrets are supplied. */
@WebListener
public class AdminBootstrapListener implements ServletContextListener {
    private static final Logger LOGGER = Logger.getLogger(AdminBootstrapListener.class.getName());
    private static final String EMAIL_ENV = "ADMIN_BOOTSTRAP_EMAIL";
    private static final String PASSWORD_ENV = "ADMIN_BOOTSTRAP_PASSWORD";
    private static final String NAME_ENV = "ADMIN_BOOTSTRAP_NAME";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        String email = trimToNull(System.getenv(EMAIL_ENV));
        String password = System.getenv(PASSWORD_ENV);
        if (email == null && (password == null || password.isBlank())) {
            return;
        }
        UserServiceImpl users = new UserServiceImpl();
        String configuredName = trimToNull(System.getenv(NAME_ENV));
        if (email == null || !users.emailHopLe(email) || !users.matKhauHopLe(password)
                || (configuredName != null && !users.hoTenHopLe(configuredName))) {
            LOGGER.severe("Admin bootstrap settings are invalid; no administrator was created.");
            return;
        }

        if (!users.getUserTheoRole(Role.ADMIN).isEmpty()) {
            LOGGER.info("Administrator already exists; bootstrap credentials were not used.");
            return;
        }

        User admin = new User();
        admin.setUserId(UUID.nameUUIDFromBytes(("initial-admin:" + email.toLowerCase())
                .getBytes(StandardCharsets.UTF_8)).toString());
        admin.setFullName(trimToNull(System.getenv(NAME_ENV)) == null
                ? "Quản trị viên" : trimToNull(System.getenv(NAME_ENV)));
        admin.setEmail(email.toLowerCase());
        admin.setPhone("0000000000");
        admin.setRole(Role.ADMIN);
        admin.setPassword(password);

        if (!users.dangKy(admin)) {
            LOGGER.severe("Initial administrator creation failed; check database constraints and bootstrap settings.");
            return;
        }
        LOGGER.info("Initial administrator created. Remove ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD from deployment settings.");
    }

    private String trimToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }
}
