package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.Shelter;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;

/** 쉼터 상세: 쉼터 + 지금 쓰는 시간표 + 근거 원문 */
@Getter
public class FindOneShelterResponseDto {
    private final Long shelterId;
    private final Long currentSourceRecordId;
    private final Long regionId;
    private final String regionName;
    private final String shelterName;
    private final String address;
    private final BigDecimal latitude;
    private final BigDecimal longitude;
    private final Integer capacity;
    private final ShelterType shelterType;
    private final EligibilityCode eligibilityCode;
    private final HoursStatus hoursStatus;
    private final CoordinateStatus coordinateStatus;
    private final Boolean isActive;
    private final List<ScheduleResponseDto> schedules;
    private final ShelterSourceResponseDto source;

    public FindOneShelterResponseDto(Shelter shelter, List<ScheduleResponseDto> schedules) {
        this.shelterId = shelter.getShelterId();
        this.currentSourceRecordId = shelter.getCurrentSourceRecord().getSourceRecordId();
        this.regionId = shelter.getRegion().getRegionId();
        this.regionName = shelter.getRegion().getRegionName();
        this.shelterName = shelter.getShelterName();
        this.address = shelter.getAddress();
        this.latitude = shelter.getLatitude();
        this.longitude = shelter.getLongitude();
        this.capacity = shelter.getCapacity();
        this.shelterType = shelter.getShelterType();
        this.eligibilityCode = shelter.getEligibilityCode();
        this.hoursStatus = shelter.getHoursStatus();
        this.coordinateStatus = shelter.getCoordinateStatus();
        this.isActive = shelter.getActive();
        this.schedules = schedules;
        this.source = new ShelterSourceResponseDto(shelter.getCurrentSourceRecord());
    }
}
