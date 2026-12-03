package kr.ac.kopo.sumteo.dto.recommendation;

import jakarta.validation.constraints.*;

import kr.ac.kopo.sumteo.constant.*;

/** 쉼터 추천 미리보기 요청. lat·lng 를 비우면 등록된 집 위치를 쓴다. riskType 은 HEAT(기본) 또는 COLD */
public record CreateRecommendationRequestDto(
        @NotNull Long elderId,
        RiskType riskType,
        Double lat,
        Double lng
) {}
