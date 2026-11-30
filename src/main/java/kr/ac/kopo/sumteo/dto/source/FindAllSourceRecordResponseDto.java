package kr.ac.kopo.sumteo.dto.source;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.SourceRecord;
import kr.ac.kopo.sumteo.util.ParseUtil;
import lombok.Getter;

import java.time.LocalDateTime;

/** 원문 목록 한 줄. rawPreview = 원문 앞 200글자 */
@Getter
public class FindAllSourceRecordResponseDto {
    private final Long sourceRecordId;
    private final String batchId;
    private final String sourceName;
    private final String datasetCode;
    private final String sourceKey;
    private final ValidationStatus validationStatus;
    private final String rejectReasonCode;
    private final String rejectField;
    private final LocalDateTime fetchedAt;
    private final String rawPreview;

    public FindAllSourceRecordResponseDto(SourceRecord record) {
        this.sourceRecordId = record.getSourceRecordId();
        this.batchId = record.getBatchId();
        this.sourceName = record.getSourceName();
        this.datasetCode = record.getDatasetCode();
        this.sourceKey = record.getSourceKey();
        this.validationStatus = record.getValidationStatus();
        this.rejectReasonCode = record.getRejectReasonCode();
        this.rejectField = record.getRejectField();
        this.fetchedAt = record.getFetchedAt();
        this.rawPreview = ParseUtil.cut(record.getRawPayload(), 200);
    }
}
