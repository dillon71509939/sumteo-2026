package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.ValidationStatus;
import kr.ac.kopo.sumteo.domain.SourceRecord;
import kr.ac.kopo.sumteo.dto.admin.RejectReasonStatResponseDto;
import kr.ac.kopo.sumteo.dto.source.ValidationCountResponseDto;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SourceRecordRepository extends JpaRepository<SourceRecord, Long> {

    /** 같은 원천·같은 시설번호·같은 내용(해시)의 원문을 이미 받았는가 */
    boolean existsBySourceNameAndDatasetCodeAndSourceKeyAndRecordHash(String sourceName, String datasetCode, String sourceKey, String recordHash);

    Optional<SourceRecord> findBySourceNameAndDatasetCodeAndSourceKeyAndRecordHash(String sourceName, String datasetCode, String sourceKey, String recordHash);

    /** 원문 목록. 조건이 null 이면 그 조건은 무시한다 */
    @Query("""
            SELECT r
            FROM SourceRecord r
            WHERE (:status IS NULL OR r.validationStatus = :status)
              AND (:batchId IS NULL OR r.batchId = :batchId)
            ORDER BY r.sourceRecordId DESC
            """)
    List<SourceRecord> findAllSourceRecord(@Param("status") ValidationStatus status, @Param("batchId") String batchId, Pageable pageable);

    /** 검사 결과별 건수 (정상 · 확인필요 · 격리) */
    @Query("""
            SELECT new kr.ac.kopo.sumteo.dto.source.ValidationCountResponseDto(r.validationStatus, COUNT(r))
            FROM SourceRecord r
            GROUP BY r.validationStatus
            """)
    List<ValidationCountResponseDto> countByValidationStatus();

    /** 사유코드별 건수 (격리 · 확인필요인 줄만 사유코드가 있다) */
    @Query("""
            SELECT new kr.ac.kopo.sumteo.dto.admin.RejectReasonStatResponseDto(r.rejectReasonCode, COUNT(r))
            FROM SourceRecord r
            WHERE r.rejectReasonCode IS NOT NULL
            GROUP BY r.rejectReasonCode
            ORDER BY r.rejectReasonCode
            """)
    List<RejectReasonStatResponseDto> countByRejectReason();
}
