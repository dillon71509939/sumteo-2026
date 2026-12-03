package kr.ac.kopo.sumteo.dto.source;

import java.util.List;

/**
 * 수집 한 번의 결과. total = 받은 줄 수, ok 정상 · review 확인필요 · rejected 격리 · unchanged 이미 받은 내용.
 * llmSkipped = LLM② 상한(수집 한 번에 200건)을 넘어 비고를 해석하지 않고 미상으로 둔 줄 수
 * unmappedHeaders = 어느 표준 필드인지 정하지 못해 쓰지 않은 열 이름
 */
public record ImportSourceResponseDto(
        String batchId,
        int total,
        int ok,
        int review,
        int rejected,
        int unchanged,
        int llmSkipped,
        List<String> unmappedHeaders
) {}
