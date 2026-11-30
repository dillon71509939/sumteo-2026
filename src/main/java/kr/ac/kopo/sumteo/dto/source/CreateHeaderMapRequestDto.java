package kr.ac.kopo.sumteo.dto.source;

import jakarta.validation.constraints.*;

import java.util.List;

/**
 * 열 이름 연결 요청. 두 가지로 쓴다.
 *   mappedField 를 주면   → 관리자가 직접 정한다
 *   mappedField 가 없으면 → LLM① 에 묻는다 (samples = 그 열의 표본 값)
 */
public record CreateHeaderMapRequestDto(
        @NotBlank @Size(max = 40) String sourceName,
        @NotBlank @Size(max = 40) String datasetCode,
        @NotBlank @Size(max = 80) String rawHeader,
        List<String> samples,
        String mappedField
) {}
