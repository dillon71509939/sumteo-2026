package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.CoordinateStatus;
import kr.ac.kopo.sumteo.constant.EligibilityCode;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.Shelter;

import java.math.BigDecimal;
import java.util.List;

/**
 * 관리자 지도에 찍을 쉼터 위치.
 * radiusM = 추천 반경(설정 sumteo.recommend.radius-m). 지도는 쉼터마다 이 반지름의 원을 그려 "안내가 닿는 곳"과 빈 곳을 보여 준다.
 */
public record FindShelterPointsResponseDto(int radiusM, List<Point> points) {

    /**
     * recommendable = 추천 판정(RecommendationService.evaluate)에서 "상태" 때문에 떨어지지 않는 곳:
     *   좌표가 의심스럽지 않고 · 누구나 쓸 수 있고(OPEN) · 운영시간을 안다.
     *   (그 시각에 열려 있는지는 특보가 난 때에 따라 달라지므로 여기서는 보지 않는다)
     */
    public record Point(Long shelterId, String shelterName, String regionName, BigDecimal latitude, BigDecimal longitude,
                        ShelterType shelterType, HoursStatus hoursStatus, EligibilityCode eligibilityCode,
                        CoordinateStatus coordinateStatus, boolean recommendable) {
        public Point(Shelter shelter) {
            this(shelter.getShelterId(), shelter.getShelterName(), shelter.getRegion().getRegionName(),
                    shelter.getLatitude(), shelter.getLongitude(), shelter.getShelterType(), shelter.getHoursStatus(),
                    shelter.getEligibilityCode(), shelter.getCoordinateStatus(),
                    shelter.getCoordinateStatus() != CoordinateStatus.SUSPECT
                            && shelter.getEligibilityCode() == EligibilityCode.OPEN
                            && shelter.getHoursStatus() != HoursStatus.UNKNOWN);
        }
    }
}
