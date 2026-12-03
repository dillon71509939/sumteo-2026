package kr.ac.kopo.sumteo.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * created_at 칸이 있는 엔티티의 부모. 저장하는 순간의 시각을 JPA 가 자동으로 채운다 (JpaConfig 의 @EnableJpaAuditing).
 * 수업 예제의 BaseTimeEntity·BaseEntity 와 같은 역할이지만, 제출한 DDL v6.7 에는
 * updated_at·created_by·updated_by 칸이 없어서 created_at 하나만 둔다.
 */
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseCreatedEntity {

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
