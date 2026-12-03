package kr.ac.kopo.sumteo.repository;

import kr.ac.kopo.sumteo.constant.ConditionCode;
import kr.ac.kopo.sumteo.constant.DayCode;
import kr.ac.kopo.sumteo.domain.ShelterSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShelterScheduleRepository extends JpaRepository<ShelterSchedule, Long> {

    /** 지금 쓰는 시간표 전부 */
    List<ShelterSchedule> findByShelter_ShelterIdAndCurrentTrue(Long shelterId);

    /** 지금 쓰는 시간표 중 그 상황(평소 / 폭염특보 시 / 한파특보 시)의 것 */
    List<ShelterSchedule> findByShelter_ShelterIdAndCurrentTrueAndConditionCode(Long shelterId, ConditionCode conditionCode);

    /** 그 요일·그 상황의 시간표 한 줄 (같은 조건이 여러 줄이면 가장 나중에 넣은 것) */
    Optional<ShelterSchedule> findFirstByShelter_ShelterIdAndCurrentTrueAndDayCodeAndConditionCodeOrderByScheduleIdDesc(
            Long shelterId, DayCode dayCode, ConditionCode conditionCode);
}
