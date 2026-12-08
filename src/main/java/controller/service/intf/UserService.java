package controller.service.intf;

import model.Role;
import model.entity.User;

import java.time.Instant;
import java.util.List;

public interface UserService {

    boolean dangKy(User user);

    boolean dangKyChoXacMinh(User user, String tokenHash, Instant expiresAt);

    boolean yeuCauDoiEmail(String userId, String email, String tokenHash, Instant expiresAt);

    User xacNhanEmail(String rawToken);

    boolean matKhauHopLe(String password);

    boolean hoTenHopLe(String fullName);

    boolean emailHopLe(String email);

    User dangNhap(String email, String password);

    boolean emailDaTonTai(String email);

    boolean xacThucMatKhau(String userId, String password);

    void dangXuat();

    boolean suaThongTin(User user);

    void doiMatKhau(String userId, String matKhauMoi);

    void xoaUser(String userId);

    User timUser(String userId);

    List<User> getDanhSachUser();

    List<User> getUserTheoRole(Role role);

    void capNhatHangKhachHang(String userId, String rankId);

    List<User> getLichSuMuaHang(String userId);
}
