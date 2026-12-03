package kr.ac.kopo.sumteo.dto.shelter;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.ShelterSchedule;
import lombok.Getter;

import java.time.LocalTime;

/** 시간표 한 줄 */
@Getter
public class ScheduleResponseDto {
    private final Long scheduleId;
    private final DayCode dayCode;
    private final ConditionCode conditionCode;
    private final LocalTime opensAt;
    private final LocalTime closesAt;
    private final LocalTime extendedClosesAt;
    private final ValidationStatus validationStatus;
    private final Origin origin;
    private final String evidenceText;

    public ScheduleResponseDto(ShelterSchedule schedule) {
        this.scheduleId = schedule.getScheduleId();
        this.dayCode = schedule.getDayCode();
        this.conditionCode = schedule.getConditionCode();
        this.opensAt = schedule.getOpensAt();
        this.closesAt = schedule.getClosesAt();
        this.extendedClosesAt = schedule.getExtendedClosesAt();
        this.validationStatus = schedule.getValidationStatus();
        this.origin = schedule.getOrigin();
        this.evidenceText = schedule.getEvidenceText();
    }
}
