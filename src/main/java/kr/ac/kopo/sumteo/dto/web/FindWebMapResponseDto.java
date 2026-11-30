package kr.ac.kopo.sumteo.dto.web;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import kr.ac.kopo.sumteo.dto.recommendation.CandidateResponseDto;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 부모님 화면에 그릴 것 전부: 특보 · 문자 본문 · 추천 쉼터 · 집 위치 */
@Getter
public class FindWebMapResponseDto {
    private final Long caseId;
    private final CaseStatus caseStatus;
    private final GuidanceMode mode;
    private final LocalDateTime openedAt;
    private final RiskType riskType;
    private final SeverityCode severityCode;
    private final RiskStatus riskStatus;
    private final String regionName;
    private final BigDecimal registeredLat;
    private final BigDecimal registeredLng;
    private final ResultCode resultCode;
    private final LocationSource locationSource;
    private final List<CandidateResponseDto> shelters;
    private final String message;
    private final String advice;

    public FindWebMapResponseDto(GuidanceCase guidanceCase, RecommendationRun run, List<CandidateResponseDto> shelters, String message) {
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        this.caseId = guidanceCase.getCaseId();
        this.caseStatus = guidanceCase.getCaseStatus();
        this.mode = guidanceCase.getMode();
        this.openedAt = guidanceCase.getOpenedAt();
        this.riskType = riskEvent.getRiskType();
        this.severityCode = riskEvent.getSeverityCode();
        this.riskStatus = riskEvent.getStatus();
        this.regionName = riskEvent.getRegion().getRegionName();
        this.registeredLat = guidanceCase.getElder().getRegisteredLat();
        this.registeredLng = guidanceCase.getElder().getRegisteredLng();
        this.resultCode = run == null ? null : run.getResultCode();
        this.locationSource = run == null ? null : run.getLocationSource();
        this.shelters = shelters;
        this.message = message;
        this.advice = riskEvent.getRiskType().getAdvice();
    }
}
