package kr.ac.kopo.sumteo.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.constant.CoordinateStatus;
import kr.ac.kopo.sumteo.constant.EligibilityCode;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.Origin;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.constant.ValidationStatus;
import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.domain.Shelter;
import kr.ac.kopo.sumteo.domain.SourceHeaderMap;
import kr.ac.kopo.sumteo.domain.SourceRecord;
import kr.ac.kopo.sumteo.dto.source.CreateHeaderMapRequestDto;
import kr.ac.kopo.sumteo.dto.source.CreateHeaderMapResponseDto;
import kr.ac.kopo.sumteo.dto.source.FindAllSourceRecordResponseDto;
import kr.ac.kopo.sumteo.dto.source.FindSourceRecordsResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.SourceException;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import kr.ac.kopo.sumteo.repository.ShelterRepository;
import kr.ac.kopo.sumteo.repository.SourceHeaderMapRepository;
import kr.ac.kopo.sumteo.repository.SourceRecordRepository;
import kr.ac.kopo.sumteo.util.GeoUtil;
import kr.ac.kopo.sumteo.util.HashUtil;
import kr.ac.kopo.sumteo.util.ParseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 수집의 "한 걸음"들 (F1 · F2 · F3). 메서드 하나 = 트랜잭션 하나다.
 *   resolveHeaders  F2      파일 1개의 열 이름을 표준 필드로 정한다 (파일당 한 번)
 *   loadOne         F1·F3   한 줄: 원문 저장 → 검사 → 쉼터 올리기 (줄마다 한 번)
 * 이 걸음들을 파일 전체에 대해 차례로 부르는 것은 SourceImportService 다.
 *
 * 격리·확인필요 사유 코드 (source_record.reject_reason_code)
 *   E01 칸 수가 열 이름과 다름   E02 쉼터 이름 없음   E11 좌표 없음·국내 범위 밖   E30 같은 파일에 같은 시설번호
 *   E40 인천 밖 (인천이 아님 = 사유 칸 sido / 인천인데 군·구 이름을 못 찾음 = 사유 칸 sigungu)
 *                                → 여기까지 REJECTED (쉼터로 올리지 않는다)
 *   E20 수용인원 이상            E21 운영시간 못 읽음  → REVIEW (올리되 그 값은 비워 둔다)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SourceRecordService {

    /** 받은 한 줄. cells = 열 이름 → 값. cellCountOk = false 면 칸 수가 열 이름과 달라 열을 믿을 수 없는 줄 */
    public record RawRow(Map<String, String> cells, String rawText, boolean cellCountOk) {
    }

    /** 한 줄을 처리한 결과. UNCHANGED = 같은 내용을 이미 받았음 */
    public enum LoadResult {
        OK, REVIEW, REJECTED, UNCHANGED
    }

    /** 표준 필드 이름. LLM① 은 이 목록 안에서만 고를 수 있다 */
    public static final List<String> STANDARD_FIELDS = List.of(
            "source_key", "shelter_name", "address", "sido", "sigungu", "latitude", "longitude", "capacity", "facility_type", "remark",
            "weekday_open", "weekday_close", "sat_open", "sat_close", "sun_open", "sun_close", "holiday_open", "holiday_close",
            "weekday_hours", "sat_hours", "sun_hours", "holiday_hours", "ignore");

    /** 규칙 사전: 자주 나오는 열 이름 → 표준 필드. 띄어쓰기·괄호·밑줄·대소문자는 무시하고 비교한다 */
    private static final Map<String, String> RULE_DICT = new LinkedHashMap<>();

    static {
        dict("source_key", "시설번호", "관리번호", "쉼터번호", "시설id", "restareano", "shltid", "id", "번호", "연번");
        dict("shelter_name", "시설명", "쉼터명", "쉼터명칭", "시설명칭", "restareanm", "shltnm", "fcltnm", "명칭");
        dict("address", "소재지도로명주소", "도로명주소", "소재지지번주소", "지번주소", "주소", "rdnmadr", "lnmadr", "detailadres", "addr");
        dict("sido", "시도명", "시도", "ctprvnnm");
        dict("sigungu", "시군구명", "시군구", "signgunm", "sigungu");
        dict("latitude", "위도", "latitude", "la", "lat");
        dict("longitude", "경도", "longitude", "lo", "lng", "lon");
        dict("capacity", "이용가능인원", "수용인원", "수용인원(명)", "이용가능인원수", "수용가능인원", "usepsblnmpr", "capacity");
        dict("facility_type", "시설구분", "시설유형", "쉼터유형", "fcltytype", "restareatype", "shlttype");
        dict("remark", "비고", "rm", "remark", "특이사항");
        dict("weekday_open", "평일운영시작시각", "평일시작시각", "wkdayoperbegintm", "weekdayopen");
        dict("weekday_close", "평일운영종료시각", "평일종료시각", "wkdayoperendtm", "weekdayclose");
        dict("sat_open", "토요일운영시작시각", "satoperbegintm");
        dict("sat_close", "토요일운영종료시각", "satoperendtm");
        dict("sun_open", "일요일운영시작시각", "sunoperbegintm");
        dict("sun_close", "일요일운영종료시각", "sunoperendtm");
        dict("holiday_open", "공휴일운영시작시각", "holidayoperbegintm");
        dict("holiday_close", "공휴일운영종료시각", "holidayoperendtm");
        dict("weekday_hours", "평일운영시간", "운영시간", "이용시간", "opertime");
        dict("sat_hours", "토요일운영시간");
        dict("sun_hours", "일요일운영시간");
        dict("holiday_hours", "공휴일운영시간", "휴일운영시간");
        // 재난안전데이터공유플랫폼의 영문 약어 열 이름 (무더위쉼터 DSSP-IF-10942 · 한파쉼터 DSSP-IF-10804)
        dict("source_key", "rstrfcltyno", "rearefcltno");
        dict("shelter_name", "rstrnm", "rearenm");
        dict("address", "rndtladres", "dtladres", "ronadaddr", "daddr");
        dict("longitude", "lot");
        dict("facility_type", "fcltyty", "fclttype");
        dict("weekday_open", "wkdayoperbegintime");
        dict("weekday_close", "wkdayoperendtime");
        dict("capacity", "utztnpsbltytnop");
        dict("remark", "rmrk");
        dict("weekday_open", "wkdyoperbgnghr");
        dict("weekday_close", "wkdyoperendhr");
        dict("sat_open", "stdyoperbgnghr");
        dict("sat_close", "stdyoperendhr");
        dict("sun_open", "sndyoperbgnghr");
        dict("sun_close", "sndyoperendhr");
        dict("holiday_open", "lhldyoperbgnghr");
        dict("holiday_close", "lhldyoperendhr");
        dict("ignore", "mdfcnhr", "inpthr", "yr", "modftime", "creattime");
        dict("ignore", "wkendhdayoperbegintime", "wkendhdayoperendtime", "chckmatternightopnat", "chckmatterwkendhdayopnat", "chckmatterstayngpsblat",
                "ar", "colrholdarcndtn", "colrholdelefn", "xcord", "ycord", "arcd", "mngdptcd", "fcltysclas", "dtstart", "dtend", "creatde", "updtde");
        dict("ignore", "데이터기준일자", "제공기관코드", "제공기관명", "referencedate", "insttcode", "insttnm", "전화번호", "phonenumber", "관리기관명", "관리기관전화번호");
    }

    private static void dict(String field, String... rawHeaders) {
        for (String header : rawHeaders) {
            RULE_DICT.put(normalize(header), field);
        }
    }

    /** 열 이름 비교용: 소문자로 바꾸고 띄어쓰기·밑줄·괄호를 뺀다 ("수용 인원(명)" = "수용인원명") */
    private static String normalize(String header) {
        return header == null ? "" : header.toLowerCase().replaceAll("[\\s_\\-()]", "");
    }

    private final SourceRecordRepository sourceRecordRepository;
    private final SourceHeaderMapRepository sourceHeaderMapRepository;
    private final ShelterRepository shelterRepository;
    private final RegionRepository regionRepository;
    private final ShelterScheduleService shelterScheduleService;
    private final LlmService llmService;
    private final ObjectMapper objectMapper;

    // =====================================================================================
    // F2. 열 이름 맞추기
    // =====================================================================================
    /**
     * 이 파일의 열 이름마다 표준 필드를 정한다. 찾는 순서:
     *   ① 이 데이터셋에서 이미 정해 둔 연결(source_header_map) → ② 규칙 사전 → ③ LLM① (켜져 있을 때만)
     *   → 어디에도 없으면 "미연결": 그 열은 쓰지 않고 unmapped 에 담아 관리자에게 알려 준다.
     * ②③의 결과(실패 포함)는 source_header_map 에 저장해 다음 수신부터 ①에서 바로 쓴다 → LLM 은 열 이름당 한 번만 부른다.
     * LLM 이 고른 필드는 표본 값이 그 종류로 읽히는지 확인하고(위도라면 숫자인지), 아니면 버린다.
     * @return 정규화한 열 이름 → 표준 필드
     */
    @Transactional
    public Map<String, String> resolveHeaders(String sourceName, String datasetCode, List<RawRow> rows, List<String> unmapped) {
        Set<String> headers = rows.get(0).cells().keySet();
        Map<String, String> headerMap = new HashMap<>();

        for (SourceHeaderMap saved : sourceHeaderMapRepository.findBySourceNameAndDatasetCode(sourceName, datasetCode)) {   // ①
            headerMap.put(normalize(saved.getRawHeader()), saved.getMappedField());
            // 예전에 LLM 이 못 맞춘 열은 다시 묻지 않되, 관리자에게는 계속 "미연결"로 알려 준다
            if (!saved.getSampleCheckPassed() && headers.contains(saved.getRawHeader())) {
                unmapped.add(saved.getRawHeader());
            }
        }

        for (String header : headers) {
            if (headerMap.containsKey(normalize(header))) {
                continue;
            }
            String field = RULE_DICT.get(normalize(header));                                                              // ②
            Origin origin = Origin.RULE;
            Long llmExecutionId = null;
            boolean passed = true;
            if (field == null && llmService.enabled()) {                                                                  // ③
                List<String> samples = sampleValues(rows, header, 20);
                if (!samples.isEmpty()) {
                    LlmService.Exec exec = llmService.mapHeader(header, samples, STANDARD_FIELDS);
                    llmExecutionId = exec.id();
                    origin = Origin.LLM;
                    if (exec.ok() && samplesFit(exec.text(), samples)) {
                        field = exec.text();
                    } else {
                        llmService.markFallback(exec.id());
                        field = "ignore";       // 쓰지 않기로 기록해 두고 다음 수신 때 다시 묻지 않는다
                        passed = false;
                    }
                }
            }
            if (field == null) {
                unmapped.add(header);           // 사전에 없고 LLM 도 꺼져 있음 → 기록하지 않는다 (LLM 을 켜면 그때 묻는다)
                continue;
            }
            if (!passed) {
                unmapped.add(header);
            }
            sourceHeaderMapRepository.save(SourceHeaderMap.builder()
                    .sourceName(sourceName)
                    .datasetCode(datasetCode)
                    .rawHeader(header)
                    .mappedField(field)
                    .origin(origin)
                    .llmExecutionId(llmExecutionId)
                    .sampleCheckPassed(passed)
                    .build());
            headerMap.put(normalize(header), field);
        }
        return headerMap;
    }

    private static List<String> sampleValues(List<RawRow> rows, String header, int max) {
        return rows.stream()
                .map(row -> row.cells().get(header))
                .filter(value -> value != null && !value.isBlank())
                .limit(max)
                .toList();
    }

    /** 표본의 70% 이상이 그 필드의 종류(숫자·시각 등)로 읽히는가 */
    private static boolean samplesFit(String field, List<String> samples) {
        long good = samples.stream().filter(sample -> switch (field) {
            case "latitude", "longitude" -> ParseUtil.parseDouble(sample) != null;
            case "capacity" -> ParseUtil.parseCapacity(sample) != null;
            case "weekday_open", "weekday_close", "sat_open", "sat_close", "sun_open", "sun_close", "holiday_open", "holiday_close" ->
                    ParseUtil.parseTime(sample) != null;
            case "weekday_hours", "sat_hours", "sun_hours", "holiday_hours" -> ParseUtil.parseHours(sample) != null;
            default -> true;
        }).count();
        return good * 100 >= samples.size() * 70L;
    }

    // =====================================================================================
    // F1 + F3. 한 줄: 원문 저장 → 검사 → 쉼터 올리기
    // =====================================================================================
    /**
     * @param headerMap       resolveHeaders 의 결과
     * @param regionIdByName  인천 군·구 이름 → region_id
     * @param keysInThisBatch 이 파일에서 이미 본 시설번호 (같은 파일 안의 중복을 잡는다)
     * @param remarkQuota     이번 수집에서 LLM② 를 부를 수 있는 남은 횟수
     */
    @Transactional
    public LoadResult loadOne(String batchId, String sourceName, String datasetCode, ShelterType shelterType, RawRow row,
                              Map<String, String> headerMap, Map<String, Long> regionIdByName, Set<String> keysInThisBatch,
                              LlmService.Quota remarkQuota) {
        // 열 이름을 표준 필드로 바꾼 값들 (ignore · 미연결 열은 빠진다. 같은 필드가 두 열이면 먼저 나온 값)
        Map<String, String> fields = new HashMap<>();
        row.cells().forEach((header, value) -> {
            String field = headerMap.get(normalize(header));
            if (field != null && !field.equals("ignore") && fields.get(field) == null) {
                fields.put(field, ParseUtil.blankToNull(value));
            }
        });

        String name = fields.get("shelter_name");
        String payload = row.cellCountOk() ? toJson(row.cells()) : row.rawText();
        String hash = HashUtil.sha256(payload);
        // 시설번호가 없으면 이름+주소로 만든 값을 대신 쓴다 (다음 수신 때 같은 시설을 알아보기 위한 열쇠)
        String sourceKey = ParseUtil.cut(fields.get("source_key") != null ? fields.get("source_key")
                : HashUtil.shortKey(name + "|" + fields.get("address")), 80);

        // 같은 내용을 이미 받았으면 아무것도 하지 않는다 (원문을 또 쌓지 않는다)
        if (sourceRecordRepository.existsBySourceNameAndDatasetCodeAndSourceKeyAndRecordHash(sourceName, datasetCode, sourceKey, hash)) {
            return LoadResult.UNCHANGED;
        }

        // ── F3 검사: 위에서부터 처음 걸리는 것 하나 ──
        Double lat = ParseUtil.parseDouble(fields.get("latitude")), lng = ParseUtil.parseDouble(fields.get("longitude"));
        Integer capacity = ParseUtil.parseCapacity(fields.get("capacity"));   // "약 300명" → 300
        Long regionId = resolveRegion(fields, regionIdByName);
        ValidationStatus status = ValidationStatus.OK;
        String reasonCode = null, reasonField = null;
        if (!row.cellCountOk()) {
            status = ValidationStatus.REJECTED; reasonCode = "E01"; reasonField = "(칸 수)";
        } else if (name == null) {
            status = ValidationStatus.REJECTED; reasonCode = "E02"; reasonField = "shelter_name";
        } else if (!GeoUtil.inKorea(lat, lng)) {
            status = ValidationStatus.REJECTED; reasonCode = "E11"; reasonField = "latitude/longitude";
        } else if (!keysInThisBatch.add(sourceKey)) {
            status = ValidationStatus.REJECTED; reasonCode = "E30"; reasonField = "source_key";
        } else if (regionId == null) {
            // 같은 E40 이라도 "인천이 아닌 줄"과 "인천인데 군·구 이름을 못 찾은 줄"은 고칠 방법이 다르므로 사유 칸으로 구분해 둔다
            status = ValidationStatus.REJECTED; reasonCode = "E40"; reasonField = isIncheon(fields) ? "sigungu" : "sido";
        } else if (fields.get("capacity") != null && (capacity == null || capacity < 1)) {
            status = ValidationStatus.REVIEW; reasonCode = "E20"; reasonField = "capacity";
            capacity = null;   // 이상한 값은 넣지 않고 비워 둔다
        }

        // ── F1 원문 저장 (격리되는 줄도 사유와 함께 남긴다) ──
        SourceRecord record = SourceRecord.builder()
                .batchId(batchId)
                .sourceName(sourceName)
                .datasetCode(datasetCode)
                .sourceKey(sourceKey)
                .recordHash(hash)
                .rawPayload(payload)
                .fetchedAt(LocalDateTime.now())
                .validationStatus(status)
                .rejectReasonCode(reasonCode)
                .rejectField(reasonField)
                .build();
        sourceRecordRepository.save(record);
        if (status == ValidationStatus.REJECTED) {
            return LoadResult.REJECTED;
        }

        // ── 쉼터 올리기: 같은 원천의 같은 시설번호면 기존 쉼터를 고치고, 처음이면 새로 만든다 ──
        Region region = regionRepository.getReferenceById(regionId);
        EligibilityCode eligibility = eligibility(fields.get("facility_type"), name);
        String shelterName = ParseUtil.cut(name, 100), address = ParseUtil.cut(fields.get("address"), 200);
        Shelter shelter = shelterRepository.findBySource(sourceName, datasetCode, sourceKey).stream().findFirst().orElse(null);
        if (shelter == null) {
            shelter = shelterRepository.save(Shelter.builder()
                    .currentSourceRecord(record)
                    .region(region)
                    .shelterName(shelterName)
                    .address(address)
                    .latitude(GeoUtil.toDecimal(lat))
                    .longitude(GeoUtil.toDecimal(lng))
                    .capacity(capacity)
                    .shelterType(shelterType)
                    .eligibilityCode(eligibility)
                    .hoursStatus(HoursStatus.UNKNOWN)
                    .coordinateStatus(CoordinateStatus.VERIFIED)
                    .active(true)
                    .build());
        } else {
            shelter.updateFromSource(record, region, shelterName, address, GeoUtil.toDecimal(lat), GeoUtil.toDecimal(lng), capacity, eligibility);
        }

        boolean hoursOk = shelterScheduleService.replaceSchedules(shelter, record.getSourceRecordId(), fields, remarkQuota);
        if (!hoursOk && status == ValidationStatus.OK) {
            record.markReview("E21", "hours");
            return LoadResult.REVIEW;
        }
        return status == ValidationStatus.OK ? LoadResult.OK : LoadResult.REVIEW;
    }

    /**
     * 어느 군·구의 쉼터인가. 시도가 인천이 아니면(시도 열이 없으면 주소에 '인천'이 없으면) 서비스 대상이 아니므로 null.
     * 시군구 열이 있으면 그것으로, 없으면 주소에서 가장 앞에 나오는 군·구 이름으로 정한다
     * ("남동구 서구로 12" 처럼 길 이름에 다른 구 이름이 섞여 있어도 앞의 것을 고른다).
     */
    private static Long resolveRegion(Map<String, String> fields, Map<String, Long> regionIdByName) {
        if (!isIncheon(fields)) {
            return null;
        }
        String sigungu = fields.get("sigungu"), address = fields.get("address");
        String text = sigungu != null ? sigungu : address;
        if (text == null) {
            return null;
        }
        Long best = null;
        int bestPosition = Integer.MAX_VALUE;
        for (Map.Entry<String, Long> entry : regionIdByName.entrySet()) {
            int position = text.indexOf(entry.getKey());
            if (position >= 0 && position < bestPosition) {
                bestPosition = position;
                best = entry.getValue();
            }
        }
        return best;
    }

    /** 시도 열이 있으면 그 값에, 없으면 주소에 '인천'이 있는가 */
    private static boolean isIncheon(Map<String, String> fields) {
        String sido = fields.get("sido"), address = fields.get("address");
        return sido != null ? sido.contains("인천") : address != null && address.contains("인천");
    }

    /**
     * 이용 자격 (F7 "회원제 아님"). 시설 유형·이름에 든 낱말로 판단한다.
     * 경로당·노인정·회원 → MEMBER_ONLY(바로 추천에서 제외, 다른 곳이 없을 때만 조건부 안내) / 관공서·도서관·은행 등 누구나 들어가는 곳 → OPEN / 그 밖 → UNKNOWN(추천 시 미확인)
     */
    private static EligibilityCode eligibility(String facilityType, String name) {
        String text = (facilityType == null ? "" : facilityType) + " " + (name == null ? "" : name);
        for (String word : List.of("경로당", "노인정", "회원")) {
            if (text.contains(word)) {
                return EligibilityCode.MEMBER_ONLY;
            }
        }
        for (String word : List.of("도서관", "주민센터", "행정복지센터", "면사무소", "동사무소", "구청", "군청", "시청", "은행", "금융", "금고", "우체국",
                "복지관", "체육관", "문화센터", "공공시설", "관공서", "보건소", "지하철", "역사", "마트", "약국")) {
            if (text.contains(word)) {
                return EligibilityCode.OPEN;
            }
        }
        return EligibilityCode.UNKNOWN;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // =====================================================================================
    // API 21 · 22
    // =====================================================================================
    /** 21. 원문 기록·검사 상태 조회 */
    public FindSourceRecordsResponseDto findSourceRecords(ValidationStatus status, String batchId, Integer limit, Integer page) {
        int size = limit == null ? 100 : Math.min(Math.max(limit, 1), 500);
        int pageNo = page == null ? 1 : Math.max(page, 1);   // 쪽 번호는 1부터 (PageRequest 는 0부터)
        Page<SourceRecord> found = sourceRecordRepository.findAllSourceRecord(status, batchId, PageRequest.of(pageNo - 1, size));
        List<FindAllSourceRecordResponseDto> records = found.stream().map(FindAllSourceRecordResponseDto::new).toList();
        return new FindSourceRecordsResponseDto(records, sourceRecordRepository.countByValidationStatus(), pageNo, size, found.getTotalElements());
    }

    /** 22. 열 이름 연결을 정한다: mappedField 를 주면 관리자가 직접, 없으면 LLM① 에 묻는다 */
    @Transactional
    public CreateHeaderMapResponseDto saveHeaderMap(CreateHeaderMapRequestDto request) {
        String field;
        Origin origin;
        Long llmExecutionId = null;
        if (request.mappedField() != null && !request.mappedField().isBlank()) {
            if (!STANDARD_FIELDS.contains(request.mappedField())) {
                throw new SourceException(ErrorCode.INVALID_STANDARD_FIELD, String.join(", ", STANDARD_FIELDS));
            }
            field = request.mappedField();
            origin = Origin.RULE;
        } else {
            List<String> samples = request.samples() == null || request.samples().isEmpty() ? List.of("(표본 없음)") : request.samples();
            LlmService.Exec exec = llmService.mapHeader(request.rawHeader(), samples, STANDARD_FIELDS);
            if (!exec.ok()) {
                return new CreateHeaderMapResponseDto(false, null, request.rawHeader(), null, null, exec.id(),
                        "LLM 이 표준 필드를 돌려주지 못했습니다. mappedField 로 직접 정하세요.");
            }
            field = exec.text();
            origin = Origin.LLM;
            llmExecutionId = exec.id();
        }

        SourceHeaderMap headerMap = sourceHeaderMapRepository
                .findBySourceNameAndDatasetCodeAndRawHeader(request.sourceName(), request.datasetCode(), request.rawHeader())
                .orElse(null);
        if (headerMap == null) {
            headerMap = sourceHeaderMapRepository.save(SourceHeaderMap.builder()
                    .sourceName(request.sourceName())
                    .datasetCode(request.datasetCode())
                    .rawHeader(request.rawHeader())
                    .mappedField(field)
                    .origin(origin)
                    .llmExecutionId(llmExecutionId)
                    .sampleCheckPassed(true)
                    .build());
        } else {
            headerMap.changeMapping(field, origin, llmExecutionId);
        }
        return new CreateHeaderMapResponseDto(true, headerMap.getHeaderMapId(), request.rawHeader(), field, origin, llmExecutionId, null);
    }
}
