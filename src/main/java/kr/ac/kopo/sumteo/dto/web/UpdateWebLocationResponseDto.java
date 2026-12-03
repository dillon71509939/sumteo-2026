package kr.ac.kopo.sumteo.dto.web;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.dto.recommendation.CandidateResponseDto;

import java.util.List;

/** 현재 위치 기준으로 다시 고른 쉼터 */
public record UpdateWebLocationResponseDto(ResultCode resultCode, List<CandidateResponseDto> shelters) {}
