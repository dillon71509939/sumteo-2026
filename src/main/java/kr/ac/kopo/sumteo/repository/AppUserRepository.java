package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    // 메서드 이름만으로 SQL 이 만들어진다: SELECT ... FROM app_user WHERE login_id = ?
    Optional<AppUser> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);
}
