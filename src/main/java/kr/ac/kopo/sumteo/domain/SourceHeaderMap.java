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

/** #09 source_header_map 한 행 = 원천의 열 이름 하나를 어느 표준 필드로 읽을지 */
@Entity
@Table(name = "source_header_map")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class SourceHeaderMap extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "header_map_id")
    private Long headerMapId;

    @Column(name = "source_name", nullable = false, length = 40)
    private String sourceName;

    @Column(name = "dataset_code", nullable = false, length = 40)
    private String datasetCode;

    @Column(name = "raw_header", nullable = false, length = 80)
    private String rawHeader;        // 원문의 열 이름 ("수용인원(명)")

    @Column(name = "mapped_field", nullable = false, length = 40)
    private String mappedField;      // 표준 필드 이름 ("capacity"). 쓰지 않는 열은 "ignore"

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Origin origin;

    @Column(name = "llm_execution_id")
    private Long llmExecutionId;

    @Column(name = "sample_check_passed", nullable = false)
    private Boolean sampleCheckPassed;   // 표본 값이 그 필드의 종류로 읽혔는가

    /** 이미 있는 연결을 다시 정한다 (관리자가 직접 고치거나, LLM 에 다시 물었을 때) */
    public void changeMapping(String mappedField, Origin origin, Long llmExecutionId) {
        this.mappedField = mappedField;
        this.origin = origin;
        this.llmExecutionId = llmExecutionId;
        this.sampleCheckPassed = true;
    }
}
