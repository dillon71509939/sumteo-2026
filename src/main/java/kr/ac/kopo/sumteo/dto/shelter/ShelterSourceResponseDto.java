package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.SourceRecord;
import lombok.Getter;

import java.time.LocalDateTime;

/** 쉼터 정보의 근거 원문 */
@Getter
public class ShelterSourceResponseDto {
    private final Long sourceRecordId;
    private final String sourceName;
    private final String datasetCode;
    private final String sourceKey;
    private final ValidationStatus validationStatus;
    private final LocalDateTime fetchedAt;
    private final String rawPayload;

    public ShelterSourceResponseDto(SourceRecord record) {
        this.sourceRecordId = record.getSourceRecordId();
        this.sourceName = record.getSourceName();
        this.datasetCode = record.getDatasetCode();
        this.sourceKey = record.getSourceKey();
        this.validationStatus = record.getValidationStatus();
        this.fetchedAt = record.getFetchedAt();
        this.rawPayload = record.getRawPayload();
    }
}
