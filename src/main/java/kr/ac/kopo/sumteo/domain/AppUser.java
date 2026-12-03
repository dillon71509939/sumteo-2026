package kr.ac.kopo.sumteo.domain;

import jakarta.persistence.*;
import kr.ac.kopo.sumteo.constant.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** #01 app_user 한 행 = 회원 한 명 (보호자 또는 관리자) */
@Entity
@DynamicUpdate
@Table(name = "app_user")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class AppUser extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // 번호는 DB 가 만든다 (AUTO_INCREMENT)
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "login_id", nullable = false, unique = true, length = 50)
    private String loginId;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;   // BCrypt 로 암호화된 값

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    @Column(length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)   // DB 에 숫자(0,1)가 아니라 이름("ADMIN")으로 저장
    @Column(name = "role_code", nullable = false)
    private Role role;

    @Column(name = "push_token")
    private String pushToken;      // 앱 알림(FCM) 기기 토큰. 없으면 null

    public void updatePushToken(String pushToken) {
        this.pushToken = pushToken;
    }

    public void updateProfile(String displayName, String phone) {
        this.displayName = displayName;
        this.phone = phone;
    }
}
