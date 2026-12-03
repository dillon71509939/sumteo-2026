package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.Shelter;
import lombok.Getter;

import java.math.BigDecimal;

/** 쉼터 목록 한 줄 */
@Getter
public class FindAllShelterResponseDto {
    private final Long shelterId;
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
    private final String regionName;

    public FindAllShelterResponseDto(Shelter shelter) {
        this.shelterId = shelter.getShelterId();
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
        this.regionName = shelter.getRegion().getRegionName();
    }
}
