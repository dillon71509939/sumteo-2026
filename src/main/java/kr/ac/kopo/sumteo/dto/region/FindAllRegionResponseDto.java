package kr.ac.kopo.sumteo.dto.region;

/** 지역 목록 한 줄. parentRegionId 가 null 이면 인천광역시, 아니면 군·구 */
public record FindAllRegionResponseDto(
        Long regionId,
        Long parentRegionId,
        String regionCode,
        String regionName,
        String kmaAreaCode,
        String airStationId
) {}
