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

/** #06 source_record 한 행 = 받은 원문 한 줄 (격리된 줄도 사유와 함께 남긴다) */
@Entity
@Table(name = "source_record")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class SourceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "source_record_id")
    private Long sourceRecordId;

    @Column(name = "batch_id", nullable = false, length = 40)
    private String batchId;          // 한 번에 받은 묶음 (파일 1개 · 소켓 1회 · API 1회)

    @Column(name = "source_name", nullable = false, length = 40)
    private String sourceName;

    @Column(name = "dataset_code", nullable = false, length = 40)
    private String datasetCode;

    @Column(name = "source_key", nullable = false, length = 80)
    private String sourceKey;        // 원천의 시설번호

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "record_hash", nullable = false, length = 64)
    private String recordHash;       // 내용의 SHA-256. 같은 내용을 다시 받았는지 알아낸다

    @Column(name = "raw_payload", nullable = false, columnDefinition = "TEXT")
    private String rawPayload;       // 원문 그대로

    @Column(name = "source_observed_at")
    private LocalDateTime sourceObservedAt;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false)
    private ValidationStatus validationStatus;

    @Column(name = "reject_reason_code", length = 10)
    private String rejectReasonCode; // E01 칸 수 · E11 좌표 · E21 운영시간 …

    @Column(name = "reject_field", length = 40)
    private String rejectField;

    /** 쉼터는 올렸지만 사람이 확인해야 하는 값이 있을 때 */
    public void markReview(String reasonCode, String field) {
        this.validationStatus = ValidationStatus.REVIEW;
        this.rejectReasonCode = reasonCode;
        this.rejectField = field;
    }
}
