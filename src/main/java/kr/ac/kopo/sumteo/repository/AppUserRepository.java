package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.constant.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    // 메서드 이름만으로 SQL 이 만들어진다: SELECT ... FROM app_user WHERE login_id = ?
    Optional<AppUser> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);

    /** 이 전화번호로 이미 가입한 계정이 있는가. 예전 계정은 - 없이 저장된 것도 있어 두 모양을 함께 넘긴다 */
    boolean existsByPhoneIn(Collection<String> phones);

    @Query("""
            SELECT u FROM AppUser u
            WHERE (:role IS NULL OR u.role = :role)
              AND (:term = '' OR LOCATE(LOWER(:term), LOWER(u.loginId)) > 0
                              OR LOCATE(LOWER(:term), LOWER(u.displayName)) > 0)
            ORDER BY u.userId DESC
            """)
    Page<AppUser> searchAccounts(@Param("role") Role role, @Param("term") String term, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM AppUser u WHERE u.userId = :userId")
    Optional<AppUser> findForProfileUpdate(@Param("userId") Long userId);
}
