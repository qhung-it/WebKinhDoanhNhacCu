package controller.User;

import com.google.gson.JsonObject;
import controller.service.impl.AccountEmailNotificationService;
import controller.service.impl.UserServiceImpl;
import controller.util.ApiUtil;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import model.entity.User;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

@WebServlet("/api/account/verify")
public class EmailVerificationServlet extends HttpServlet {
    private final UserServiceImpl users = new UserServiceImpl();
    private final AccountEmailNotificationService mail = new AccountEmailNotificationService();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        JsonObject body = request.getContentType() != null
                && request.getContentType().toLowerCase(Locale.ROOT).contains("application/json")
                ? ApiUtil.body(request) : new JsonObject();
        String code = request.getParameter("code");
        if (code == null) code = ApiUtil.str(body, "code");

        User verified = users.xacNhanEmail(code);
        if (verified == null) {
            ApiUtil.error(response, 400, "Mã không hợp lệ hoặc đã hết hạn.");
            return;
        }
        mail.sendWelcome(verified);
        ApiUtil.ok(response, Map.of("message", "Email đã được xác nhận. Bạn có thể đăng nhập."));
    }
}
