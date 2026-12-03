package kr.ac.kopo.sumteo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * JPA Auditing 켜기: 엔티티를 저장할 때 created_at 을 자동으로 채운다 (domain/BaseCreatedEntity).
 * 수업 예제에는 "누가"(created_by)를 채우는 LoginUserAuditorAware 도 있지만,
 * 제출한 DDL v6.7 에 created_by 칸이 없어서 숨터에서는 쓰지 않는다.
 */
@Configuration
@EnableJpaAuditing
public class JpaConfig {
}
