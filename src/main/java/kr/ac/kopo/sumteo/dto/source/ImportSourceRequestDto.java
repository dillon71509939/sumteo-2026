package kr.ac.kopo.sumteo.dto.source;

import jakarta.validation.constraints.*;

import kr.ac.kopo.sumteo.constant.*;

/** CSV 올리기 요청. csv = 파일 내용 전체(첫 줄이 열 이름). shelterType = HEAT 무더위쉼터 / COLD 한파쉼터 */
public record ImportSourceRequestDto(
        @NotBlank @Size(max = 40) String sourceName,
        @NotBlank @Size(max = 40) String datasetCode,
        @NotNull ShelterType shelterType,
        @NotBlank String csv
) {}
