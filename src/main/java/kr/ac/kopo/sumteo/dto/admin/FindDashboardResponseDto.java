package kr.ac.kopo.sumteo.dto.admin;

import kr.ac.kopo.sumteo.dto.guidance.FindAllGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.dto.source.ValidationCountResponseDto;

import java.util.List;

/** 관리자 대시보드 (F13): 데이터 · 특보 · 안내 · 발송 · LLM 지표와 확인할 목록 */
public record FindDashboardResponseDto(
        List<ValidationCountResponseDto> sources,
        List<RejectReasonStatResponseDto> rejectReasons,
        ShelterStatResponseDto shelters,
        RiskStatResponseDto risk,
        CaseStatResponseDto cases,
        DeliveryStatResponseDto deliveries,
        List<LlmStatResponseDto> llm,
        List<InactiveLinkResponseDto> inactiveLinks,
        List<FindAllGuidanceCaseResponseDto> recentCases
) {}
