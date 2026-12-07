package kr.ac.kopo.sumteo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.constant.ConditionCode;
import kr.ac.kopo.sumteo.constant.DayCode;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.Origin;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.constant.ValidationStatus;
import kr.ac.kopo.sumteo.domain.Shelter;
import kr.ac.kopo.sumteo.domain.ShelterSchedule;
import kr.ac.kopo.sumteo.repository.ShelterScheduleRepository;
import kr.ac.kopo.sumteo.util.ParseUtil;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 쉼터 운영시간표(#08)를 다루는 한 곳.
 *   읽기  hours()            "그 날 그 쉼터가 몇 시부터 몇 시까지 여는가" — 추천·지도·안내문이 모두 이 값을 쓴다
 *   쓰기  replaceSchedules() 새 원문을 받았을 때 시간표를 통째로 바꾼다 (규칙 10)
 *         readExtension()    비고에서 "특보 시 연장" 시각 읽기 (F4: 규칙 readByRule 먼저 → 못 읽으면 LLM② readByLlm). 요일마다 다를 수 있다
 *         closureOf()        비고의 휴관·미운영 읽기: 쉬는 요일을 읽었으면 그 날만 닫힌 것으로, 못 읽었으면 시간표를 "확인 필요"로
 *         holdForClosure()   이미 들어와 있는 쉼터에 위 결과를 반영 (비고 다시 읽기)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShelterScheduleService {

    /** 그 날의 운영시간. known = false 면 "모름" (시간표가 없거나 확인이 필요한 상태) */
    public record Hours(boolean known, LocalTime opens, LocalTime closes) {
        public static Hours unknown() {
            return new Hours(false, null, null);
        }

        /** 그 날은 쉬는 날 — 시간표는 알지만 하루 종일 닫혀 있다 (openAt 이 언제나 false) */
        public static Hours closedAllDay() {
            return new Hours(true, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        }

        public boolean openAt(LocalTime time) {
            return known && !time.isBefore(opens) && time.isBefore(closes);
        }
    }

    /**
     * 특보 시 연장 운영: 어떤 특보일 때(condition) 요일마다 몇 시까지(closesByDay). origin = 읽은 쪽(RULE 정규식 / LLM).
     * closes = 그중 가장 늦은 시각 (화면에 한 줄로 보여 줄 때 쓴다).
     * 비고가 "(평일) 09~21, (주말, 공휴일) 10~18" 처럼 요일을 나눠 적었으면 요일마다 다른 시각이 들어간다 (이슈 #3).
     */
    public record Extension(ConditionCode condition, LocalTime closes, Origin origin, Long llmExecutionId, Map<DayCode, LocalTime> closesByDay) {
    }

    /**
     * 요일을 나눠 적은 꼴: "(평일) 09~21", "주말·공휴일 10:00~18:00", "토요일 9시~13시".
     * 요일 말과 시각 사이에 짧은 말이 끼어도 읽는다: "평일에는 야간(18시~23시)", "평일 기준 10:00 ~ 18:00" (실제 수집 원문에서 나온 꼴)
     */
    private static final String DAY_WORD = "평일|주중|주말|토요일|일요일|공휴일|휴일";
    private static final Pattern BY_DAY = Pattern.compile(
            "((?:" + DAY_WORD + ")(?:\\s*[,·/및]\\s*(?:" + DAY_WORD + "))*)[^\\d\\n]{0,12}?"
                    + "(\\d{1,2})(?:\\s*[:시]\\s*(\\d{1,2})?\\s*분?)?\\s*[~\\-∼～]\\s*(\\d{1,2})(?:\\s*[:시]\\s*(\\d{1,2})?\\s*분?)?");
    private static final Pattern DAY_MENTION = Pattern.compile(DAY_WORD);

    /** "주말, 공휴일" → [SAT, SUN, HOLIDAY] */
    private static Set<DayCode> daysOf(String words) {
        Set<DayCode> days = EnumSet.noneOf(DayCode.class);
        Matcher m = DAY_MENTION.matcher(words);
        while (m.find()) {
            switch (m.group()) {
                case "평일", "주중" -> days.add(DayCode.WEEKDAY);
                case "주말" -> { days.add(DayCode.SAT); days.add(DayCode.SUN); }
                case "토요일" -> days.add(DayCode.SAT);
                case "일요일" -> days.add(DayCode.SUN);
                default -> days.add(DayCode.HOLIDAY);
            }
        }
        return days;
    }

    /** 시·분 숫자 → 시각. 24시는 하루의 끝(23:59). 말이 안 되는 숫자면 null */
    private static LocalTime timeOf(int hour, int minute) {
        return hour == 24 && minute == 0 ? LocalTime.of(23, 59)
                : hour <= 23 && minute <= 59 ? LocalTime.of(hour, minute) : null;
    }

    /** 한 시각을 여러 요일에 똑같이 넣은 표 */
    private static Map<DayCode, LocalTime> sameFor(Set<DayCode> days, LocalTime time) {
        Map<DayCode, LocalTime> map = new EnumMap<>(DayCode.class);
        days.forEach(day -> map.put(day, time));
        return map;
    }

    private static Extension extension(ConditionCode condition, Map<DayCode, LocalTime> byDay, Origin origin, Long llmExecutionId) {
        LocalTime latest = byDay.values().stream().max(Comparator.naturalOrder()).orElseThrow();
        return new Extension(condition, latest, origin, llmExecutionId, byDay);
    }

    /** 규칙이 읽는 꼴: "…21시까지…", "…21:30까지…", "…오후 9시까지…" */
    private static final Pattern UNTIL = Pattern.compile("(오전|오후|밤|저녁)?\\s*(\\d{1,2})\\s*(?:시|:)\\s*(\\d{1,2})?\\s*(?:분)?\\s*까지");

    /** 시간표에 넣는 요일 순서와, 표준 필드 이름의 앞부분 (weekday_open · sat_hours …) */
    private static final Map<DayCode, String> DAY_FIELD_PREFIX = Map.of(
            DayCode.WEEKDAY, "weekday", DayCode.SAT, "sat", DayCode.SUN, "sun", DayCode.HOLIDAY, "holiday");

    private final ShelterScheduleRepository shelterScheduleRepository;
    private final HolidayService holidayService;
    private final LlmService llmService;
    private final ObjectMapper objectMapper;

    // ───────────── 읽기 ─────────────
    /**
     * @param riskType 폭염이면 "폭염특보 시 연장", 한파면 "한파특보 시 연장" 줄을 본다
     * @param warning  경보 단계인가. 경보일 때만 연장 시각을 적용한다
     */
    public Hours hours(Long shelterId, LocalDate date, RiskType riskType, boolean warning) {
        ShelterSchedule normal = shelterScheduleRepository
                .findFirstByShelter_ShelterIdAndCurrentTrueAndDayCodeAndConditionCodeOrderByScheduleIdDesc(
                        shelterId, holidayService.dayCode(date), ConditionCode.NORMAL)
                .orElse(null);
        if (normal == null || normal.getValidationStatus() != ValidationStatus.OK
                || normal.getOpensAt() == null || normal.getClosesAt() == null) {
            return Hours.unknown();
        }
        DayCode today = holidayService.dayCode(date);
        if (closedOn(normal.getEvidenceText(), date, today)) {
            return Hours.closedAllDay();   // 비고에 "월요일 휴관"이라고 적힌 곳의 월요일
        }
        LocalTime closes = normal.getClosesAt();
        if (warning) {
            ConditionCode condition = riskType == RiskType.COLD ? ConditionCode.COLD_WARNING : ConditionCode.HEAT_WARNING;
            LocalTime extended = shelterScheduleRepository
                    .findByShelter_ShelterIdAndCurrentTrueAndConditionCode(shelterId, condition).stream()
                    .filter(s -> s.getDayCode() == today)   // 연장 시각도 요일마다 다를 수 있다 (평일 21시, 주말 18시)
                    .filter(s -> s.getValidationStatus() == ValidationStatus.OK && s.getExtendedClosesAt() != null)
                    .max(Comparator.comparing(ShelterSchedule::getScheduleId))
                    .map(ShelterSchedule::getExtendedClosesAt)
                    .orElse(null);
            if (extended != null && extended.isAfter(closes)) {
                closes = extended;
            }
        }
        return new Hours(true, normal.getOpensAt(), closes);
    }

    // ───────────── 쓰기 ─────────────
    /**
     * 쉼터의 시간표를 통째로 바꾼다 (규칙 10: 기존 줄 비활성화 + 새 줄 적재를 같은 트랜잭션에서).
     * 요일별 시작·종료 시각을 읽어 한 줄씩 넣는다. 못 읽거나 순서가 이상하면 그 요일은 REVIEW 로 남긴다.
     * 원문에 없는 요일은 넣지 않는다 → 추천 때 "운영시간 미상"이 된다 (없는 정보를 지어내지 않는다).
     * @param fields 표준 필드 이름 → 값 (weekday_open, weekday_close, sat_hours, remark …)
     * @return 읽은 시간표가 모두 정상이면 true
     */
    @Transactional
    public boolean replaceSchedules(Shelter shelter, Long sourceRecordId, Map<String, String> fields, LlmService.Quota remarkQuota) {
        shelterScheduleRepository.findByShelter_ShelterIdAndCurrentTrue(shelter.getShelterId())
                .forEach(ShelterSchedule::retire);

        boolean allOk = true;
        int validDays = 0;
        Closure closure = closureOf(fields.get("remark"));
        boolean closureNoted = closure != null && closure.whole();   // 통째로 쉰다 → 시간표를 읽었더라도 "확인 필요"로 둔다
        for (DayCode day : DayCode.values()) {
            String prefix = DAY_FIELD_PREFIX.get(day);
            String open = fields.get(prefix + "_open"), close = fields.get(prefix + "_close"), both = fields.get(prefix + "_hours");
            if (open == null && close == null && both == null) {
                continue;   // 이 요일 정보는 원문에 없음
            }
            LocalTime opens, closes;
            String evidence;
            if (open != null || close != null) {            // 시작·종료가 따로 있는 양식
                opens = ParseUtil.parseTime(open);
                closes = ParseUtil.parseTime(close);
                evidence = open + "~" + close;
            } else {                                        // "9시~18시" 처럼 한 칸에 있는 양식
                LocalTime[] range = ParseUtil.parseHours(both);
                opens = range == null ? null : range[0];
                closes = range == null ? null : range[1];
                evidence = both;
            }
            boolean valid = opens != null && closes != null && closes.isAfter(opens);   // 다음 날로 넘어가는 운영(22시~06시)은 지원하지 않는다
            if (valid && closureNoted) {
                evidence = CLOSURE_NOTE + " " + evidence;
            } else if (valid && closure != null) {
                evidence = closure.marker() + " " + evidence;   // 쉬는 요일만 적힌 곳 → 그 날만 닫힌 것으로 본다 (hours)
            }
            boolean usable = valid && !closureNoted;
            shelterScheduleRepository.save(ShelterSchedule.builder()
                    .shelter(shelter)
                    .sourceRecordId(sourceRecordId)
                    .dayCode(day)
                    .conditionCode(ConditionCode.NORMAL)
                    .opensAt(valid ? opens : null)
                    .closesAt(valid ? closes : null)
                    .current(true)
                    .validationStatus(usable ? ValidationStatus.OK : ValidationStatus.REVIEW)
                    .origin(Origin.RULE)
                    .evidenceText(ParseUtil.cut(evidence, 300))
                    .build());
            if (usable) {
                validDays++;
            } else {
                allOk = false;
            }
        }
        HoursStatus hoursStatus = validDays > 0 ? HoursStatus.VERIFIED : HoursStatus.UNKNOWN;

        // F4: 비고에 "특보 시 연장"이 있으면 연장 마감 시각을 따로 한 줄 넣는다
        String remark = fields.get("remark");
        if (remark != null && looksLikeExtension(remark)) {
            Extension extension = readExtension(sourceRecordId, shelter.getShelterType(), remark, remarkQuota);
            if (extension != null) {
                insertExtension(shelter, sourceRecordId, extension, remark);
                if (extension.origin() == Origin.LLM && validDays == 0) {
                    hoursStatus = HoursStatus.LLM_PARSED;
                }
            } else {
                allOk = false;   // 읽지 못함 → 원문은 남아 있고, 사람이 확인해야 한다 (규칙 11)
            }
        }
        shelter.changeHoursStatus(closureNoted ? HoursStatus.UNKNOWN : hoursStatus);
        if (validDays == 0) {
            allOk = false;       // 쓸 수 있는 시간표가 하나도 없음
        }
        return allOk;
    }

    /** 시간표 근거 앞에 붙이는 표시 */
    public static final String CLOSURE_NOTE = "[비고에 휴관·미운영]";

    /**
     * 비고가 말하는 휴관·미운영.
     *   whole = true  어느 날인지 알 수 없거나 통째로 쉰다 → 운영시간을 "확인 필요"로 내려 바로 추천에서 뺀다
     *   whole = false 쉬는 날을 읽었다(days) → 그 날만 닫힌 것으로 본다. days 의 글자: 월 화 수 목 금 토 일 공휴일
     */
    public record Closure(boolean whole, Set<String> days) {
        /** 시간표 근거 앞에 붙이는 표시: "[쉬는 날 월,공휴일]". hours() 가 이 표시를 읽어 그 날을 닫힌 날로 본다 */
        public String marker() {
            return "[쉬는 날 " + String.join(",", days) + "]";
        }
    }

    private static final String CLOSED_WORD = "휴관|휴무|미운영|운영중단|운영중지|폐쇄";
    /** "쉰다"는 말 하나하나 */
    private static final Pattern CLOSED = Pattern.compile(CLOSED_WORD);
    /** 요일에 붙은 "쉰다": "월요일 휴관", "월요일은 한파쉼터 미운영", "토·일요일 및 공휴일 휴무", "주말 휴관" */
    private static final Pattern CLOSED_DAY = Pattern.compile(
            "((?:(?:[월화수목금토일](?:요일)?|주말|공휴일)[,·/및과와]?)*(?:[월화수목금토일]요일|주말|공휴일))(?:(?!운영)[^.,;\\n\\d]){0,10}?(" + CLOSED_WORD + ")"
                    + "(?:(?:(?!운영)[^.,;\\n\\d]){0,6}?(?:" + CLOSED_WORD + "))*");   // "월요일 휴관으로 미운영" — 바로 이어지는 말은 같은 요일 이야기다
    private static final Pattern DAY_TOKEN = Pattern.compile("공휴일|주말|[월화수목금토일]");

    /**
     * 비고에서 휴관·미운영을 읽는다. 그런 말이 없으면 null.
     * "휴관·미운영·운영중단·폐쇄"가 전부 요일에 붙어 있을 때만 "그 요일에 쉰다"로 읽고, 하나라도 요일 없이 나오면 통째로 쉬는 것으로 본다
     * ("월요일 휴관" → 월요일만 / "○○사업 시행에 따라 미운영" → 통째로). 헷갈리면 닫힌 쪽으로 읽는다.
     * "휴무"는 요일에 붙었을 때만 센다("공휴일 휴무" → 공휴일만). 요일 없는 "휴무"는 무엇이 쉬는지 알 수 없어 건드리지 않는다.
     */
    public static Closure closureOf(String remark) {
        if (remark == null) {
            return null;
        }
        String text = remark.replaceAll("\\s+", "");
        Set<String> days = new java.util.LinkedHashSet<>();
        Matcher byDay = CLOSED_DAY.matcher(text);
        int attachedStrong = 0;   // 요일에 붙은 "휴관·미운영…" ("휴무"는 따로 센다)
        while (byDay.find()) {
            Matcher inside = CLOSED.matcher(byDay.group());   // 이 요일 구절 안의 "쉰다"는 말들 (휴관으로 미운영 = 2개)
            while (inside.find()) {
                if (!inside.group().equals("휴무")) {
                    attachedStrong++;
                }
            }
            Matcher token = DAY_TOKEN.matcher(byDay.group(1).replace("요일", ""));
            while (token.find()) {
                if (token.group().equals("주말")) {
                    days.add("토");
                    days.add("일");
                } else {
                    days.add(token.group());
                }
            }
        }
        int strong = 0;           // 비고 전체의 "휴관·미운영…"
        Matcher any = CLOSED.matcher(text);
        while (any.find()) {
            if (!any.group().equals("휴무")) {
                strong++;
            }
        }
        if (strong > attachedStrong) {
            return new Closure(true, Set.of());   // 요일 없이 "미운영"이라고만 적힌 데가 있다 → 통째로
        }
        return days.isEmpty() ? null : new Closure(false, days);
    }

    /** 그 날이 근거에 적힌 "쉬는 날"인가. 공휴일은 요일과 상관없이 "공휴일"로 본다 */
    private static boolean closedOn(String evidence, LocalDate date, DayCode today) {
        if (evidence == null || !evidence.startsWith("[쉬는 날 ")) {
            return false;
        }
        List<String> days = List.of(evidence.substring("[쉬는 날 ".length(), evidence.indexOf(']')).split(","));
        String weekday = String.valueOf("월화수목금토일".charAt(date.getDayOfWeek().getValue() - 1));
        return days.contains(weekday) || (today == DayCode.HOLIDAY && days.contains("공휴일"));
    }

    /** 이미 들어와 있는 쉼터에 휴관·미운영을 반영한 결과 */
    public enum Held { NOTHING, WHOLE, DAYS }

    /**
     * 이미 들어와 있는 쉼터를 비고의 휴관·미운영대로 맞춘다 (비고 다시 읽기가 쉼터마다 부른다).
     *   통째로 쉼  → 평소 시간표를 "확인 필요"로 내린다
     *   쉬는 요일  → 시간표는 그대로 쓰되 "쉬는 날" 표시를 붙인다. 전에 통째로 내렸던 곳이면 되살린다
     * @return 이번에 바꾼 것이 있으면 그 종류, 이미 맞춰져 있으면 NOTHING
     */
    @Transactional
    public Held holdForClosure(Shelter shelter, Closure closure) {
        boolean changed = false;
        List<ShelterSchedule> rows = shelterScheduleRepository.findByShelter_ShelterIdAndCurrentTrueAndConditionCode(shelter.getShelterId(), ConditionCode.NORMAL);
        if (closure.whole()) {
            for (ShelterSchedule row : rows) {
                if (row.getValidationStatus() == ValidationStatus.OK) {
                    row.holdForReview(CLOSURE_NOTE);
                    changed = true;
                }
            }
            if (shelter.getHoursStatus() != HoursStatus.UNKNOWN) {
                shelter.changeHoursStatus(HoursStatus.UNKNOWN);
                changed = true;
            }
            return changed ? Held.WHOLE : Held.NOTHING;
        }
        boolean anyUsable = false;
        for (ShelterSchedule row : rows) {
            changed |= row.markClosedDays(closure.marker(), CLOSURE_NOTE);
            anyUsable |= row.getValidationStatus() == ValidationStatus.OK;
        }
        if (anyUsable && shelter.getHoursStatus() == HoursStatus.UNKNOWN) {
            shelter.changeHoursStatus(HoursStatus.VERIFIED);
            changed = true;
        }
        return changed ? Held.DAYS : Held.NOTHING;
    }

    public static boolean looksLikeExtension(String remark) {
        return remark.contains("연장") || remark.contains("특보") || remark.contains("폭염") || remark.contains("한파");
    }

    /**
     * 비고에서 연장 마감 시각을 읽는다. ① 규칙(정규식) 먼저 → ② 못 읽을 때만 LLM② → 둘 다 실패면 null.
     * LLM② 가 돌려준 시각은 그 숫자가 비고 원문에 실제로 있는지 LlmService 가 확인한 것만 받는다.
     * @param remarkQuota 수집 한 번의 LLM② 상한. null 이면 상한 없음 (관리자가 쉼터 1곳을 직접 해석할 때)
     */
    @Transactional
    public Extension readExtension(Long sourceRecordId, ShelterType shelterType, String remark, LlmService.Quota remarkQuota) {
        Extension byRule = readByRule(shelterType, remark);
        return byRule != null ? byRule : readByLlm(sourceRecordId, shelterType, remark, remarkQuota);
    }

    private static ConditionCode conditionOf(ShelterType shelterType) {
        return shelterType == ShelterType.COLD ? ConditionCode.COLD_WARNING : ConditionCode.HEAT_WARNING;
    }

    /** 요일을 말하지 않았으면 모든 요일에, 말했으면 그 요일에만 적용한다 ("평일 폭염특보 시 21시까지" → 평일만) */
    private static Set<DayCode> appliesTo(String remark) {
        Set<DayCode> mentioned = daysOf(remark);
        return mentioned.isEmpty() ? EnumSet.allOf(DayCode.class) : mentioned;
    }

    /** ① 규칙으로만 읽는다. LLM 을 부르지 않으므로 몇 번을 돌려도 비용이 없다 */
    public Extension readByRule(ShelterType shelterType, String remark) {
        ConditionCode condition = conditionOf(shelterType);
        Set<DayCode> appliesTo = appliesTo(remark);

        // ①-1 규칙: "~까지"가 여러 번 나오면 가장 늦은 시각이 연장 마감이다 ("평소 18시까지, 특보 시 21시까지 연장" → 21시)
        LocalTime latest = null;
        Matcher m = UNTIL.matcher(remark);
        while (m.find()) {
            int hour = Integer.parseInt(m.group(2));
            if (m.group(1) != null && !m.group(1).equals("오전") && hour < 12) {
                hour += 12;                                   // 오후·밤·저녁 9시 → 21시
            }
            LocalTime time = timeOf(hour, m.group(3) == null ? 0 : Integer.parseInt(m.group(3)));
            if (time != null && (latest == null || time.isAfter(latest))) {
                latest = time;
            }
        }
        if (latest != null) {
            return extension(condition, sameFor(appliesTo, latest), Origin.RULE, null);
        }

        // ①-2 규칙: "까지"가 없고 요일을 나눠 적은 꼴 "(평일) 09~21, (주말, 공휴일) 10~18" → 요일마다 그 범위의 끝 시각 (이슈 #3)
        Map<DayCode, LocalTime> byDay = new EnumMap<>(DayCode.class);
        Matcher d = BY_DAY.matcher(remark);
        while (d.find()) {
            LocalTime end = timeOf(Integer.parseInt(d.group(4)), d.group(5) == null ? 0 : Integer.parseInt(d.group(5)));
            if (end != null) {
                daysOf(d.group(1)).forEach(day -> byDay.merge(day, end, (a, b) -> a.isAfter(b) ? a : b));
            }
        }
        return byDay.isEmpty() ? null : extension(condition, byDay, Origin.RULE, null);
    }

    /**
     * ② LLM② 로 읽는다. 부르기 전에 전에 읽어 둔 기록을 먼저 본다 (이슈 #3: 같은 문장을 쉼터마다 다시 물어 사용량이 넘쳤다):
     *   전에 읽어 시간표에 넣어 둔 답이 있으면 그대로 쓰고, 전에 읽지 못한 문장이면 묻지 않고,
     *   이번 수집에서 이미 물어본 문장이면 그 답을 다시 쓴다. 문장은 띄어쓰기만 무시하고 견준다.
     */
    @Transactional
    public Extension readByLlm(Long sourceRecordId, ShelterType shelterType, String remark, LlmService.Quota remarkQuota) {
        ConditionCode condition = conditionOf(shelterType);
        Set<DayCode> appliesTo = appliesTo(remark);
        String key = LlmService.remarkKey(TextUtil.maskPhone(remark));

        if (remarkQuota != null) {
            if (remarkQuota.getLearned() == null) {
                remarkQuota.setLearned(learnedFromSchedules());
                remarkQuota.setHopeless(llmService.hopelessRemarks());
            }
            LlmService.Learned known = remarkQuota.getLearned().get(LlmService.remarkKey(ParseUtil.cut(remark, 300)));
            if (known != null) {
                return extension(condition, known.closesByDay(), Origin.LLM, known.llmExecutionId());
            }
            if (remarkQuota.getHopeless().contains(key)) {
                return null;
            }
        }
        if (!llmService.enabled()) {
            return null;
        }
        LlmService.Exec exec = remarkQuota == null ? null : remarkQuota.answered(key);
        if (exec == null) {
            if (remarkQuota != null && !remarkQuota.take()) {
                return null;                                  // 이번 상한을 넘었거나, LLM 쪽 사용량이 다 찼다 → 미상으로 둔다
            }
            exec = llmService.parseRemark(sourceRecordId, remark);
            if (remarkQuota != null) {
                remarkQuota.remember(key, exec);
                if (exec.limited()) {
                    remarkQuota.stop();                       // LLM 이 "사용량 초과"라고 답했다 → 이번에는 더 부르지 않는다
                }
            }
        }
        if (!exec.ok()) {
            return null;                                      // 실패 기록(fallback)은 LlmService 가 이미 남겼다
        }
        try {
            JsonNode json = objectMapper.readTree(exec.text());
            String parsedCondition = json.hasNonNull("condition") ? json.get("condition").asText() : "NORMAL";
            ConditionCode finalCondition = parsedCondition.equals("HEAT_WARNING") ? ConditionCode.HEAT_WARNING
                    : parsedCondition.equals("COLD_WARNING") ? ConditionCode.COLD_WARNING : condition;

            // LLM 이 요일별로 답했으면 그대로, 한 시각만 답했으면 비고가 말한 요일(없으면 모든 요일)에 넣는다
            Map<DayCode, LocalTime> llmByDay = new EnumMap<>(DayCode.class);
            JsonNode perDay = json.path("extended_by_day");
            for (DayCode day : DayCode.values()) {
                if (perDay.hasNonNull(day.name())) {
                    llmByDay.put(day, LlmService.timeOf(perDay.get(day.name()).asText()));
                }
            }
            if (llmByDay.isEmpty() && json.hasNonNull("extended_closes_at")) {
                llmByDay.putAll(sameFor(appliesTo, LlmService.timeOf(json.get("extended_closes_at").asText())));
            }
            if (llmByDay.isEmpty()) {
                llmService.markFallback(exec.id());           // 형식은 맞지만 연장 시각이 없음
                return null;
            }
            return extension(finalCondition, llmByDay, Origin.LLM, exec.id());
        } catch (Exception e) {
            llmService.markFallback(exec.id());
            return null;
        }
    }

    /** 전에 LLM② 가 읽어 시간표에 넣어 둔 답들: 근거 원문(띄어쓰기 뺀 열쇠) → 요일별 시각. 같은 문장이면 가장 먼저 넣은 쉼터의 것을 쓴다 */
    private Map<String, LlmService.Learned> learnedFromSchedules() {
        Map<String, Long> ownerByKey = new HashMap<>();
        Map<String, LlmService.Learned> learned = new HashMap<>();
        for (ShelterSchedule row : shelterScheduleRepository.findByOriginAndCurrentTrueAndExtendedClosesAtIsNotNullOrderByScheduleId(Origin.LLM)) {
            if (row.getEvidenceText() == null) {
                continue;
            }
            String key = LlmService.remarkKey(row.getEvidenceText());
            Long shelterId = row.getShelter().getShelterId();
            if (!ownerByKey.computeIfAbsent(key, k -> shelterId).equals(shelterId)) {
                continue;                                     // 같은 문장을 가진 다른 쉼터의 줄 — 한 쉼터 것만 본다
            }
            learned.computeIfAbsent(key, k -> new LlmService.Learned(new EnumMap<>(DayCode.class), row.getLlmExecutionId()))
                    .closesByDay().put(row.getDayCode(), row.getExtendedClosesAt());
        }
        return learned;
    }

    /** 연장 줄을 요일마다 한 줄씩 넣는다. 같은 상황의 옛 연장 줄은 비활성화한다 */
    @Transactional
    public Long insertExtension(Shelter shelter, Long sourceRecordId, Extension extension, String remark) {
        shelterScheduleRepository.findByShelter_ShelterIdAndCurrentTrueAndConditionCode(shelter.getShelterId(), extension.condition())
                .forEach(ShelterSchedule::retire);
        Long firstId = null;
        for (Map.Entry<DayCode, LocalTime> entry : extension.closesByDay().entrySet()) {
            ShelterSchedule schedule = ShelterSchedule.builder()
                    .shelter(shelter)
                    .sourceRecordId(sourceRecordId)
                    .llmExecutionId(extension.llmExecutionId())
                    .dayCode(entry.getKey())
                    .conditionCode(extension.condition())
                    .extendedClosesAt(entry.getValue())
                    .current(true)
                    .validationStatus(ValidationStatus.OK)
                    .origin(extension.origin())
                    .evidenceText(ParseUtil.cut(remark, 300))
                    .build();
            shelterScheduleRepository.save(schedule);
            if (firstId == null) {
                firstId = schedule.getScheduleId();
            }
        }
        return firstId;
    }
}
