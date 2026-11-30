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

/** #13 candidate_evaluation 한 행 = 추천 한 번에서 쉼터 한 곳을 어떻게 판정했나 (빠진 곳도 이유와 함께 남긴다) */
@Entity
@Table(name = "candidate_evaluation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CandidateEvaluation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "evaluation_id")
    private Long evaluationId;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shelter_id", nullable = false)
    private Shelter shelter;

    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "rank_no")
    private Integer rankNo;          // 추천된 곳만 1~3, 나머지는 null

    @Enumerated(EnumType.STRING)
    @Column(name = "decision_code", nullable = false)
    private DecisionCode decisionCode;

    @Column(name = "distance_m", nullable = false)
    private Integer distanceM;

    @Column(name = "reason_codes", length = 100)
    private String reasonCodes;      // ReasonCode 이름 (TOO_FAR · MEMBER_ONLY …)
}
