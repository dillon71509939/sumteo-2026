package kr.ac.kopo.sumteo.domain;

import jakarta.persistence.*;
import kr.ac.kopo.sumteo.constant.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** #02 care_link 한 행 = 보호자 한 명과 부모님 한 분의 연결 (N:M) */
@Entity
@Table(name = "care_link")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CareLink extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "care_link_id")
    private Long careLinkId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "guardian_id", nullable = false)
    private AppUser guardian;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "elder_id", nullable = false)
    private ElderProfile elder;

    @Column(name = "relationship_label", length = 20)
    private String relationshipLabel;   // 자녀 · 배우자 …

    @Enumerated(EnumType.STRING)
    @Column(name = "status_code", nullable = false)
    private LinkStatus status;

    public boolean isActive() {
        return status == LinkStatus.ACTIVE;
    }

    public void activate() {
        this.status = LinkStatus.ACTIVE;
    }

    public void release() {
        this.status = LinkStatus.RELEASED;
    }
}
