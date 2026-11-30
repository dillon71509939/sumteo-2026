package kr.ac.kopo.sumteo.dto.recommendation;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 추천 1회의 기록 + 후보 전부 (빠진 곳과 이유 포함) */
@Getter
public class FindOneRecommendationResponseDto {
    private final Long runId;
    private final Long elderId;
    private final Long caseId;
    private final Long queryRegionId;
    private final RequestSource requestSource;
    private final LocationSource locationSource;
    private final BigDecimal queryLat;
    private final BigDecimal queryLng;
    private final Integer accuracyM;
    private final Integer eventRevision;
    private final ResultCode resultCode;
    private final LocalDateTime evaluatedAt;
    private final List<CandidateResponseDto> candidates;

    public FindOneRecommendationResponseDto(RecommendationRun run, List<CandidateResponseDto> candidates) {
        this.runId = run.getRunId();
        this.elderId = run.getElderId();
        this.caseId = run.getCaseId();
        this.queryRegionId = run.getQueryRegionId();
        this.requestSource = run.getRequestSource();
        this.locationSource = run.getLocationSource();
        this.queryLat = run.getQueryLat();
        this.queryLng = run.getQueryLng();
        this.accuracyM = run.getAccuracyM();
        this.eventRevision = run.getEventRevision();
        this.resultCode = run.getResultCode();
        this.evaluatedAt = run.getEvaluatedAt();
        this.candidates = candidates;
    }
}
