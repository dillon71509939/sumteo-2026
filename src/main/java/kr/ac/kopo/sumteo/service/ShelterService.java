package kr.ac.kopo.sumteo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.Shelter;
import kr.ac.kopo.sumteo.dto.shelter.CountShelterResponseDto;
import kr.ac.kopo.sumteo.dto.shelter.FindAllShelterResponseDto;
import kr.ac.kopo.sumteo.dto.shelter.FindOneShelterResponseDto;
import kr.ac.kopo.sumteo.dto.shelter.ParseScheduleRequestDto;
import kr.ac.kopo.sumteo.dto.shelter.ParseScheduleResponseDto;
import kr.ac.kopo.sumteo.dto.shelter.ScheduleResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.ShelterException;
import kr.ac.kopo.sumteo.repository.ShelterRepository;
import kr.ac.kopo.sumteo.repository.ShelterScheduleRepository;
import kr.ac.kopo.sumteo.dto.shelter.FindShelterPointsResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.util.Comparator;
import java.util.Iterator;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

/** 쉼터 조회 · 비고 해석 (API 명세서 23~25번) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShelterService {

    private static final int PAGE_SIZE = 100;   // 목록 한 쪽

    private final ShelterRepository shelterRepository;
    private final ShelterScheduleRepository shelterScheduleRepository;
    private final ShelterScheduleService shelterScheduleService;
    private final LlmService llmService;
    private final ObjectMapper objectMapper;

    @Value("${sumteo.recommend.radius-m}")
    private int radiusM;

    /** 24. 쉼터 목록 (앞에서 300곳). 조건은 없으면 무시. sort: region · hours · capacity · 그 밖은 최근 등록순 */
    /** page 를 주면 한 쪽에 100곳씩 그 쪽을(1부터), 안 주면 전처럼 앞에서 300곳을 돌려준다 */
    public List<FindAllShelterResponseDto> findAllShelter(Long regionId, ShelterType shelterType, String keyword, String sort, Integer page) {
        String q = keyword == null || keyword.isBlank() ? null : keyword.trim();
        PageRequest pageRequest = page == null ? PageRequest.of(0, 300) : PageRequest.of(Math.max(page, 1) - 1, PAGE_SIZE);
        return shelterRepository.findAllShelter(regionId, shelterType, q, sort == null ? "recent" : sort, pageRequest).stream()
                .map(FindAllShelterResponseDto::new)
                .toList();
    }

    /** 목록과 같은 조건에 맞는 쉼터 수와 한 쪽의 크기 */
    public CountShelterResponseDto countShelter(Long regionId, ShelterType shelterType, String keyword) {
        String q = keyword == null || keyword.isBlank() ? null : keyword.trim();
        return new CountShelterResponseDto(shelterRepository.countShelter(regionId, shelterType, q), PAGE_SIZE);
    }

    /** 관리자 지도: 쓰고 있는 쉼터의 위치 전부 + 추천 반경. 지도에서 안내가 닿지 않는 빈 곳을 찾는 데 쓴다 */
    public FindShelterPointsResponseDto findPoints(ShelterType shelterType) {
        return new FindShelterPointsResponseDto(radiusM,
                shelterRepository.findActiveForMap(shelterType).stream().map(FindShelterPointsResponseDto.Point::new).toList());
    }

    /** 25. 쉼터 상세: 지금 쓰는 시간표(평일 → 토 → 일 → 공휴일 순)와 근거 원문까지 */
    public FindOneShelterResponseDto findOne(Long shelterId) {
        Shelter shelter = findShelter(shelterId);
        List<ScheduleResponseDto> schedules = shelterScheduleRepository.findByShelter_ShelterIdAndCurrentTrue(shelterId).stream()
                .map(ScheduleResponseDto::new)
                .sorted(Comparator.comparing(ScheduleResponseDto::getDayCode).thenComparing(ScheduleResponseDto::getConditionCode))
                .toList();
        return new FindOneShelterResponseDto(shelter, schedules);
    }

    /**
     * 23. 비고 해석을 관리자가 직접 돌린다. 수집 때와 같은 길(ShelterScheduleService.readExtension):
     * 규칙으로 먼저 읽고, 못 읽을 때만 LLM②. 읽은 연장 시각을 시간표에 넣는다.
     */
    @Transactional
    public ParseScheduleResponseDto parseSchedule(Long shelterId, ParseScheduleRequestDto request) {
        Shelter shelter = findShelter(shelterId);
        String remark = request == null || request.remark() == null || request.remark().isBlank()
                ? remarkOf(shelter.getCurrentSourceRecord().getRawPayload())
                : request.remark();
        if (remark == null) {
            throw new ShelterException(ErrorCode.NO_REMARK_TO_PARSE);
        }
        Long sourceRecordId = shelter.getCurrentSourceRecord().getSourceRecordId();
        ShelterScheduleService.Extension extension = shelterScheduleService.readExtension(sourceRecordId, shelter.getShelterType(), remark, null);
        if (extension == null) {
            String hint = llmService.enabled()
                    ? "연장 시각을 읽지 못했습니다. LLM 기록 탭에서 실패 사유를 확인하세요."
                    : "규칙으로 읽지 못했고 LLM 이 꺼져 있습니다 (sumteo.llm.base-url).";
            return new ParseScheduleResponseDto(false, null, remark, null, null, null, null, hint);
        }
        Long scheduleId = shelterScheduleService.insertExtension(shelter, sourceRecordId, extension, remark);
        return new ParseScheduleResponseDto(true, scheduleId, remark, extension.condition(), extension.closes(),
                extension.origin(), extension.llmExecutionId(), null);
    }

    /** 비고 다시 읽기의 쉼터 한 곳 결과 */
    public enum Refreshed { NO_REMARK, SAME, HELD, BY_RULE, BY_LLM, WAITING }

    /**
     * 쉼터 한 곳의 비고를 다시 읽어 연장 시각을 맞춘다 (RemarkRefreshService 가 쉼터마다 부른다).
     *   규칙으로 읽히면  지금 시간표와 다를 때만 고친다 (규칙이 나아지면 예전에 못 읽은 곳이 따라온다)
     *   규칙이 못 읽으면 연장 줄이 아직 없는 곳만 LLM② 에 맡긴다 (이미 읽어 둔 곳은 다시 묻지 않는다)
     */
    @Transactional
    public Refreshed refreshExtension(Long shelterId, LlmService.Quota quota) {
        Shelter shelter = findShelter(shelterId);
        if (shelter.getCurrentSourceRecord() == null) {
            return Refreshed.NO_REMARK;
        }
        String remark = remarkOf(shelter.getCurrentSourceRecord().getRawPayload());
        if (ShelterScheduleService.saysClosed(remark)) {   // 휴관·미운영이 적힌 곳은 연장 시각을 볼 것 없이 바로 추천에서 내린다
            return shelterScheduleService.holdForClosure(shelter) ? Refreshed.HELD : Refreshed.SAME;
        }
        if (remark == null || !ShelterScheduleService.looksLikeExtension(remark)) {
            return Refreshed.NO_REMARK;
        }
        Long sourceRecordId = shelter.getCurrentSourceRecord().getSourceRecordId();
        Map<String, java.time.LocalTime> now = new HashMap<>();   // "HEAT_WARNING/SAT" → 21:00
        shelterScheduleRepository.findByShelter_ShelterIdAndCurrentTrue(shelterId).stream()
                .filter(row -> row.getExtendedClosesAt() != null)
                .forEach(row -> now.put(row.getConditionCode() + "/" + row.getDayCode(), row.getExtendedClosesAt()));

        ShelterScheduleService.Extension byRule = shelterScheduleService.readByRule(shelter.getShelterType(), remark);
        if (byRule != null) {
            Map<String, java.time.LocalTime> wanted = new HashMap<>();
            byRule.closesByDay().forEach((day, time) -> wanted.put(byRule.condition() + "/" + day, time));
            if (wanted.equals(now)) {
                return Refreshed.SAME;
            }
            shelterScheduleService.insertExtension(shelter, sourceRecordId, byRule, remark);
            return Refreshed.BY_RULE;
        }
        if (!now.isEmpty()) {
            return Refreshed.SAME;
        }
        ShelterScheduleService.Extension byLlm = shelterScheduleService.readByLlm(sourceRecordId, shelter.getShelterType(), remark, quota);
        if (byLlm == null) {
            return Refreshed.WAITING;
        }
        shelterScheduleService.insertExtension(shelter, sourceRecordId, byLlm, remark);
        return Refreshed.BY_LLM;
    }

    /** 원문(JSON)에서 비고 칸의 값을 꺼낸다 */
    private String remarkOf(String rawPayload) {
        try {
            JsonNode json = objectMapper.readTree(rawPayload);
            for (Iterator<String> names = json.fieldNames(); names.hasNext(); ) {
                String name = names.next();
                String key = name.toLowerCase();
                boolean isRemark = key.contains("비고") || key.equals("rm") || key.contains("remark");
                JsonNode value = json.get(name);
                if (isRemark && !value.isNull() && !value.asText().isBlank()) {
                    return value.asText();
                }
            }
        } catch (Exception e) {
            // 칸 수가 안 맞아 원문 줄 그대로 저장된 경우 → JSON 이 아니다
        }
        return null;
    }

    private Shelter findShelter(Long shelterId) {
        return shelterRepository.findById(shelterId)
                .orElseThrow(() -> new ShelterException(ErrorCode.NOT_FOUND_SHELTER));
    }
}
