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

/** #08 shelter_schedule 한 행 = 쉼터의 요일별 운영시간 한 줄, 또는 특보 시 연장 마감 한 줄(요일마다 따로) */
@Entity
@Table(name = "shelter_schedule")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ShelterSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "schedule_id")
    private Long scheduleId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shelter_id", nullable = false)
    private Shelter shelter;

    @Column(name = "source_record_id", nullable = false)
    private Long sourceRecordId;     // 근거 원문 번호

    @Column(name = "llm_execution_id")
    private Long llmExecutionId;     // LLM② 가 읽었으면 그 호출 번호

    @Enumerated(EnumType.STRING)
    @Column(name = "day_code", nullable = false)
    private DayCode dayCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_code", nullable = false)
    private ConditionCode conditionCode;

    @Column(name = "opens_at")
    private LocalTime opensAt;

    @Column(name = "closes_at")
    private LocalTime closesAt;

    @Column(name = "extended_closes_at")
    private LocalTime extendedClosesAt;   // 특보 시 연장 마감

    @Column(name = "is_current", nullable = false)
    private Boolean current;         // 지금 쓰는 시간표인가. 새 원문을 받으면 옛 줄은 false 로 바꾼다 (규칙 10)

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false)
    private ValidationStatus validationStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Origin origin;

    @Column(name = "evidence_text", length = 300)
    private String evidenceText;     // 근거가 된 원문 글자

    public void retire() {
        this.current = false;
    }

    /**
     * 이 줄에 "쉬는 날" 표시를 붙이고 다시 쓸 수 있게 한다 (비고가 "월요일 휴관"처럼 쉬는 요일을 밝힌 경우).
     * 통째로 내렸던 줄(holdForReview)이면 그 표시를 지우고, 시각이 읽혀 있으면 정상으로 되돌린다.
     * @return 바뀐 것이 있으면 true
     */
    public boolean markClosedDays(String marker, String holdNote) {
        String text = this.evidenceText == null ? "" : this.evidenceText;
        if (text.startsWith(holdNote)) {
            text = text.substring(holdNote.length()).trim();
        }
        if (text.startsWith("[쉬는 날 ")) {
            text = text.substring(text.indexOf(']') + 1).trim();
        }
        String wanted = (marker + " " + text).trim();
        wanted = wanted.length() > 300 ? wanted.substring(0, 300) : wanted;
        ValidationStatus status = this.opensAt != null && this.closesAt != null ? ValidationStatus.OK : this.validationStatus;
        boolean changed = !wanted.equals(this.evidenceText) || status != this.validationStatus;
        this.evidenceText = wanted;
        this.validationStatus = status;
        return changed;
    }

    /** 이 줄을 "확인 필요"로 내린다 (비고에 휴관·미운영이 적혀 있어 시간표만 믿을 수 없을 때). note 는 근거 원문 앞에 붙는다 */
    public void holdForReview(String note) {
        this.validationStatus = ValidationStatus.REVIEW;
        if (this.evidenceText == null || !this.evidenceText.startsWith(note)) {
            String text = note + " " + (this.evidenceText == null ? "" : this.evidenceText);
            this.evidenceText = text.length() > 300 ? text.substring(0, 300) : text.trim();
        }
    }
}
