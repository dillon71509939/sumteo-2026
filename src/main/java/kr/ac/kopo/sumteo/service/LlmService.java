package kr.ac.kopo.sumteo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kr.ac.kopo.sumteo.client.LlmClient;
import kr.ac.kopo.sumteo.constant.DayCode;
import kr.ac.kopo.sumteo.constant.LlmFailReason;
import kr.ac.kopo.sumteo.constant.LlmUseCase;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.domain.LlmExecution;
import kr.ac.kopo.sumteo.repository.LlmExecutionRepository;
import kr.ac.kopo.sumteo.util.ParseUtil;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM 을 쓰는 3곳을 한 군데서 부르고, 모든 호출을 llm_execution(#16)에 남긴다 (규칙 11).
 *   ① mapHeader      열 이름 → 표준 필드        (수집 F2)
 *   ② parseRemark    비고 문장 → 연장 마감 시각  (수집 F4)
 *   ③ composeMessage 사실 → 안내 문장           (안내 F8·F12)
 *
 * 세 곳 모두 같은 순서다: 전화번호 가리기 → LLM 호출 → 형식 검사 → 사실 검사 → 기록 → 결과(Exec) 돌려주기.
 * 검사에 떨어지면 ok=false 로 돌려주고, 부르는 쪽이 "쓰지 않음 · 미상 · 템플릿"으로 대체한다. 자동 재시도는 없다.
 * LLM 은 판단을 하지 않는다 — 어느 쉼터를 고를지, 누구에게 보낼지는 전부 자바 코드가 정한다.
 * ② 는 같은 문장을 다시 묻지 않는다: 수집 한 번의 상한 · 호출 간격 · 이미 읽은 답과 읽지 못한 문장의 기억을 Quota 가 들고 다닌다.
 *
 * ★ 클래스에 @Transactional 이 없다. LLM 답을 기다리는 동안(최대 8초) DB 트랜잭션을 열어 두지 않기 위해서다.
 *   기록은 호출이 끝난 뒤 llmExecutionRepository.save() 한 번으로 남는다 (save 는 그 안에서 짧게 트랜잭션을 연다).
 */
@Service
@RequiredArgsConstructor
public class LlmService {

    public static final String PROMPT_VERSION = "v2";

    /** 시설 이름처럼 보이는 낱말(…도서관 · …경로당 …). 안내문에 이런 낱말이 있으면 우리가 준 쉼터 이름의 일부여야 한다 */
    private static final Pattern PLACE_WORD = Pattern.compile("[가-힣A-Za-z0-9]*(?:도서관|경로당|노인정|복지관|센터|회관|민원실|보건소|은행)");

    /** 2차 알림 문장에 꼭 있어야 하는 말: 부모님이 아직 열지 않으셨다 ("열지 않으셨", "열어 보지 않으셨", "안 여셨") */
    private static final Pattern NOT_OPENED = Pattern.compile("열지\\s*(?:않|못)|열어\\s*보지\\s*(?:않|못)|안\\s*여[셨시]|확인하지\\s*(?:않|못)");

    /** 호출 1번의 결과. id = llm_execution 번호, ok = 검사를 모두 통과해 써도 되는가, text = 쓸 값 */
    public record Exec(Long id, boolean ok, String text, boolean limited) {
        public Exec(Long id, boolean ok, String text) {
            this(id, ok, text, false);
        }
    }

    /** 전에 LLM② 가 읽어 둔 답 한 건: 요일별 연장 마감 시각과, 그 답을 낸 호출 기록 번호 */
    public record Learned(Map<DayCode, LocalTime> closesByDay, Long llmExecutionId) {
    }

    /** LLM 이 준 "HH:MM" → 시각. "24:00" 은 하루의 끝(23:59)으로 읽는다 (규칙 쪽과 같은 약속). 모양이 다르면 예외 */
    public static LocalTime timeOf(String hhmm) {
        return "24:00".equals(hhmm) ? LocalTime.of(23, 59) : LocalTime.parse(hhmm);
    }

    /** 같은 문장인지 견줄 때 쓰는 열쇠: 띄어쓰기만 없앤다. 숫자·글자는 그대로 둔다 (숫자가 곧 우리가 읽으려는 답이므로) */
    public static String remarkKey(String remark) {
        return remark == null ? "" : remark.replaceAll("\\s+", "");
    }

    /**
     * 수집 한 번에 LLM② 를 부를 수 있는 횟수 (기획안 6-2: 적재당 상한 200건).
     * take() 가 false 를 돌려주면 그 줄은 LLM 을 부르지 않고 미상으로 둔다. skipped = 그렇게 넘어간 줄 수.
     * 같은 비고 문장의 답은 기억해 두고 다시 묻지 않는다 (answered · remember).
     * LLM 쪽에서 "사용량 초과"가 오면 stop() 으로 남은 횟수를 0 으로 만든다 — 실패할 호출을 계속 보내지 않는다.
     */
    public static class Quota {
        private int left;
        private int skipped;
        private int calls;
        private long lastCallAt;
        private final long gapMs;
        private final Map<String, Exec> answers = new HashMap<>();
        private Map<String, Learned> learned;   // 전에 LLM② 가 읽어 시간표에 넣어 둔 답 (처음 필요할 때 한 번 읽는다)
        private Set<String> hopeless;           // 전에 물어봤지만 읽지 못한 문장 — 다시 묻지 않는다

        public Map<String, Learned> getLearned() {
            return learned;
        }

        public void setLearned(Map<String, Learned> learned) {
            this.learned = learned;
        }

        public Set<String> getHopeless() {
            return hopeless;
        }

        public void setHopeless(Set<String> hopeless) {
            this.hopeless = hopeless;
        }

        public int getLeft() {
            return left;
        }

        public Exec answered(String remark) {
            return answers.get(remark);
        }

        public void remember(String remark, Exec exec) {
            answers.put(remark, exec);
        }

        public void stop() {
            left = 0;
        }

        public Quota(int limit) {
            this(limit, 0);
        }

        /** @param gapMs LLM② 호출 사이에 두는 간격(밀리초). 0 이면 두지 않는다 */
        public Quota(int limit, long gapMs) {
            this.left = limit;
            this.gapMs = gapMs;
        }

        /**
         * 한 번 부를 차례를 얻는다. LLM 은 "1분에 몇 번"까지만 받는다(12/7 새벽 429 의 원인) —
         * 그래서 앞 호출과 gapMs 만큼 사이를 두고 부른다. 이미 읽은 답은 다시 묻지 않으므로 실제로 부르는 문장은 몇 개뿐이라 오래 걸리지 않는다.
         */
        public boolean take() {
            if (left > 0) {
                left--;
                long wait = lastCallAt + gapMs - System.currentTimeMillis();
                if (calls > 0 && wait > 0) {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                lastCallAt = System.currentTimeMillis();
                calls++;
                return true;
            }
            skipped++;
            return false;
        }

        public int getCalls() {
            return calls;
        }

        public int getSkipped() {
            return skipped;
        }
    }

    private final LlmClient llmClient;
    private final LlmExecutionRepository llmExecutionRepository;
    private final ObjectMapper objectMapper;

    public boolean enabled() {
        return llmClient.enabled();
    }

    // ───────────── ① 열 이름 맞추기 ─────────────
    /** 형식 검사: 답이 {"field":"..."} 이고 그 이름이 표준 필드 목록에 있어야 한다 */
    public Exec mapHeader(String rawHeader, List<String> samples, List<String> standardFields) {
        String system = "너는 공공데이터 CSV 열 이름을 표준 필드로 연결하는 도우미다. 반드시 JSON 한 줄 {\"field\":\"...\"} 로만 답하라. "
                + "field 는 다음 중 하나: " + String.join(", ", standardFields) + ". 해당 없으면 ignore.";
        String user = TextUtil.maskPhone("열 이름: " + rawHeader + "\n표본 값: " + String.join(" | ", samples.subList(0, Math.min(5, samples.size()))));
        LlmClient.Result result = llmClient.complete(system, user);

        String field = null;
        boolean formatOk = false;
        if (result.ok()) {
            JsonNode json = readJson(result.text());
            field = json == null || !json.hasNonNull("field") ? null : json.get("field").asText();
            formatOk = field != null && standardFields.contains(field);
        }
        Long id = record(LlmUseCase.HEADER_MAP, null, null, null, user, result, formatOk, formatOk ? Boolean.TRUE : null);
        return new Exec(id, formatOk, field);
    }

    // ───────────── ② 비고 해석 ─────────────
    /**
     * 사실 검사: LLM 이 돌려준 시각의 "시" 숫자가 비고 원문에 따로 떨어진 숫자로 있어야 한다.
     *   22:00 이라고 답했으면 원문에 22 또는 10 이 있어야 한다 (120 속의 2, 2026 속의 20 은 세지 않는다).
     * 원문에 없는 시각을 지어냈으면 버린다.
     * @return ok 일 때 text = JSON 글자 {"extended_closes_at":"HH:MM","condition":"..."}
     */
    public Exec parseRemark(Long sourceRecordId, String remark) {
        String system = "쉼터 운영 비고 문장에서 운영시간을 뽑는다. JSON 한 줄로만 답하라: "
                + "{\"opens_at\":\"HH:MM\"|null,\"closes_at\":\"HH:MM\"|null,\"extended_closes_at\":\"HH:MM\"|null,\"condition\":\"NORMAL|HEAT_WARNING|COLD_WARNING\","
                + "\"extended_by_day\":{\"WEEKDAY\":\"HH:MM\"|null,\"SAT\":\"HH:MM\"|null,\"SUN\":\"HH:MM\"|null,\"HOLIDAY\":\"HH:MM\"|null}|null}. "
                + "특보 때 마감 시각이 평일·토·일·공휴일마다 다르게 적혀 있으면 extended_by_day 에 나눠 적어라. "
                + "문장에 없는 시각을 만들어내지 마라. 모르면 null.";
        String masked = TextUtil.maskPhone(remark);   // 비고에 적힌 문의 전화번호는 보내지 않는다
        String user = "비고: " + masked;
        LlmClient.Result result = llmClient.complete(system, user);

        boolean formatOk = false, factOk = false;
        JsonNode json = null;
        if (result.ok()) {
            json = readJson(result.text());
            formatOk = json != null && json.isObject();
            if (formatOk) {
                try {
                    factOk = true;
                    List<String> times = new ArrayList<>();
                    for (String key : List.of("opens_at", "closes_at", "extended_closes_at")) {
                        if (json.hasNonNull(key)) {
                            times.add(json.get(key).asText());
                        }
                    }
                    for (JsonNode perDay : json.path("extended_by_day")) {   // 요일별로 답한 시각도 똑같이 검사한다
                        if (!perDay.isNull()) {
                            times.add(perDay.asText());
                        }
                    }
                    for (String time : times) {
                        int hour = "24:00".equals(time) ? 24 : timeOf(time).getHour();   // "24시까지"라고 적힌 비고가 실제로 있다
                        int hour12 = hour > 12 ? hour - 12 : hour;
                        if (!hasNumber(masked, hour) && !hasNumber(masked, hour12)) {
                            factOk = false;
                            break;
                        }
                    }
                } catch (RuntimeException e) {
                    formatOk = false;   // "HH:MM" 모양이 아님
                    factOk = false;
                }
            }
        }
        Long id = record(LlmUseCase.REMARK_PARSE, sourceRecordId, null, null, user, result, formatOk, formatOk ? factOk : null);
        return new Exec(id, formatOk && factOk, json == null ? null : json.toString(),
                result.failReason() == LlmFailReason.LIMIT_REACHED);
    }

    /**
     * 전에 LLM② 에 물어봤지만 읽지 못한 비고 문장들 (띄어쓰기를 뺀 열쇠). 이 문장들은 다시 묻지 않는다.
     * "읽지 못함" = 답은 왔는데 사실 검사에 떨어졌거나 연장 시각이 없었던 것, 또는 형식 오류가 3번 쌓인 것.
     * 사용량 초과·시간 초과처럼 LLM 이 답을 못 한 경우는 세지 않는다 — 그건 다시 물어볼 일이다.
     */
    public Set<String> hopelessRemarks() {
        Set<String> hopeless = new HashSet<>();
        Map<String, Integer> formatFails = new HashMap<>();
        for (LlmExecution x : llmExecutionRepository.findByUseCaseAndFallbackAppliedTrue(LlmUseCase.REMARK_PARSE)) {
            String input = x.getInputMasked() == null ? "" : x.getInputMasked();
            String key = remarkKey(input.startsWith("비고: ") ? input.substring(4) : input);
            String raw = x.getRawOutput() == null ? "" : x.getRawOutput();
            boolean llmDidNotAnswer = x.getFailReason() == LlmFailReason.LIMIT_REACHED || x.getFailReason() == LlmFailReason.TIMEOUT
                    || raw.contains("429") || raw.contains("quota") || raw.contains("RESOURCE_EXHAUSTED");
            if (llmDidNotAnswer) {
                continue;
            }
            if (Boolean.TRUE.equals(x.getFormatCheck())) {
                hopeless.add(key);                                   // 형식은 맞았는데 쓸 수 없는 답
            } else if (formatFails.merge(key, 1, Integer::sum) >= 3) {
                hopeless.add(key);
            }
        }
        return hopeless;
    }

    /** 글 안에 그 숫자가 "따로 떨어져" 있는가. hasNumber("120명, 21시", 2) = false, hasNumber("21시까지", 21) = true */
    private static boolean hasNumber(String text, int number) {
        return Pattern.compile("(?<!\\d)0?" + number + "(?!\\d)").matcher(text).find();
    }

    // ───────────── ③ 안내문 ─────────────
    /**
     * facts(사실)만 주고 문장을 받은 뒤, 받은 문장을 다시 읽어 검사한다 (기획안 6-2: "생성문을 규칙 파서로 다시 읽어 대조").
     * @param shown 이 문장에 적어도 되는 쉼터들. 이름과 마감 시각은 반드시 그대로 있어야 하고, 이 밖의 장소·시각·거리가 있으면 탈락
     *
     * 2차 알림(MESSAGE_ESCALATION)은 "부모님이 아직 열지 않으셨다"가 알림의 전부다. 실서버에서 LLM 이 이 말을 빼고
     * 1차 알림과 같은 문장("문자가 함께 갔으니 전화해 주세요")을 쓴 일이 있어, 그 말이 없으면 떨어뜨리고 기본 문장을 쓴다.
     */
    public Exec composeMessage(Long caseId, Long runId, LlmUseCase useCase, RecipientType audience,
                               Map<String, Object> facts, List<RecommendationService.Selected> shown) {
        // 조사를 LLM 에게 고르게 하면 "센터이" 나 "센터이/가" 가 나온다(둘 다 실서버에서 나옴). 받침은 서버가 보고 조사까지 붙여서 준다
        String subject = shown.isEmpty() ? "(이름)" : shown.get(0).name() + TextUtil.josa(shown.get(0).name(), "이", "가");
        String system = "너는 폭염·한파·미세먼지 안내문을 쓰는 도우미다. 주어진 사실(JSON)만 사용하고 새로운 장소·시각·수치를 절대 만들지 마라. "
                + (audience == RecipientType.ELDER
                ? "어르신용: 존댓말, 3~4문장, 120자 이내. 무슨 특보인지 말하고, nearest_shelter 가 있으면 '집 가까이 " + subject + " (마감 시각)까지 열어요'처럼 "
                + "이름과 마감 시각을 그대로 적는다. more_count 가 있으면 '그 밖에 N곳이 더 있어요'라고만 덧붙인다(다른 쉼터 이름은 쓰지 않는다). "
                + "advice 의 문장을 글자 그대로 넣는다. '대피'라는 말은 쓰지 않는다. 마지막에 '지도 보기 ▶' 만 둔다(지도를 보라는 말을 따로 쓰지 않는다)."
                : useCase == LlmUseCase.MESSAGE_ESCALATION
                ? "자녀용 2차 알림: 2문장, 100자 이내. 부모님이 안내 문자를 아직 '열지 않으셨다'는 것을 반드시 그 말로 적고, 확인 전화를 권한다. "
                + "'문자가 함께 갔다'는 말은 쓰지 않는다."
                : "자녀용: 2~3문장, 120자 이내. 어느 지역에 무슨 특보인지 말한다. nearest_shelter 는 부모님 댁 근처의 쉼터다: "
                + "'부모님 댁에서 걸어서 약 N분인 " + subject + " (마감 시각)까지 열어요'처럼 사실로만 적는다(walk_minutes 가 없으면 걷는 시간은 빼고 적는다). "
                + "읽는 사람(자녀)에게 쉼터를 이용하라고 하지 않는다. 부모님께 문자가 함께 갔음을 알리고 확인 전화를 권한다. '대피'라는 말은 쓰지 않는다.")
                + " 결과는 문장만 출력한다.";
        String user = TextUtil.maskPhone(toJson(facts));
        LlmClient.Result result = llmClient.complete(system, user);

        boolean formatOk = result.ok() && result.text() != null && !result.text().isBlank() && result.text().length() <= 300;
        // 꼭 있어야 하는 말: 2차 알림의 "열지 않으셨다", 부모님 문자의 행동요령(advice). 쓰면 안 되는 말: 더위·추위 쉼터에 "대피", 자녀에게 "이용하세요"
        Object advice = facts.get("advice");
        LlmFailReason problem = !formatOk ? null
                : useCase == LlmUseCase.MESSAGE_ESCALATION && !NOT_OPENED.matcher(result.text()).find() ? LlmFailReason.MISSING_FACT
                : audience == RecipientType.ELDER && advice != null && !squeeze(result.text()).contains(squeeze(advice.toString())) ? LlmFailReason.MISSING_FACT
                : result.text().contains("대피") || (audience == RecipientType.GUARDIAN && result.text().contains("이용하세요")) ? LlmFailReason.UNKNOWN_FACT
                : wrongParticle(result.text(), shown) ? LlmFailReason.PARSE_ERROR
                : factProblem(result.text(), shown);
        boolean factOk = formatOk && problem == null;
        Long id = record(useCase, null, caseId, runId, user, result, formatOk, formatOk ? factOk : null, problem);
        return new Exec(id, formatOk && factOk, formatOk ? result.text().trim() : null);
    }

    /** 쉼터 이름 뒤의 조사가 받침과 어긋났거나("행정복지센터이 열어요") 고르지 않았는가("센터이/가"). 둘 다 실서버에서 나온 문장. 걸리면 기본 문장을 쓴다 */
    private static boolean wrongParticle(String text, List<RecommendationService.Selected> shown) {
        if (text.contains("이/가") || text.contains("은/는") || text.contains("을/를") || text.contains("(이)")) {
            return true;   // 조사를 고르지 않고 둘 다 적은 문장 ("행정복지센터이/가 열어요")
        }
        for (RecommendationService.Selected shelter : shown) {
            String wrong = TextUtil.josa(shelter.name(), "가", "이");   // 받침이 있으면 "가", 없으면 "이" 가 틀린 조사다
            if (text.contains(shelter.name() + wrong + " ")) {
                return true;
            }
        }
        return false;
    }

    /** 견줄 때 띄어쓰기와 마침표는 무시한다 */
    private static String squeeze(String text) {
        return text.replaceAll("[\\s.]", "");
    }

    /**
     * LLM 이 쓴 문장이 우리가 준 사실만 담고 있는가. 넷 중 하나라도 어긋나면 그 이유를 돌려준다 (다 맞으면 null).
     *   ①이 어긋나면 MISSING_FACT(줘야 할 사실을 빠뜨림), ②③④가 어긋나면 UNKNOWN_FACT(준 적 없는 사실을 씀).
     *   ① 준 쉼터의 이름과 마감 시각("밤 9시")이 글자 그대로 있다
     *   ② 문장에 적힌 시각은 모두 준 마감 시각이다        (없는 시각을 지어내지 않았다)
     *   ③ 문장에 적힌 거리는 모두 준 거리다                (없는 거리를 지어내지 않았다)
     *   ④ 시설 이름처럼 보이는 낱말은 모두 준 쉼터 이름의 일부다  (없는 시설을 지어내지 않았다)
     */
    private static LlmFailReason factProblem(String text, List<RecommendationService.Selected> shown) {
        for (RecommendationService.Selected shelter : shown) {                                    // ①
            if (!text.contains(shelter.name()) || !text.contains(TextUtil.koTime(shelter.closesAt()))) {
                return LlmFailReason.MISSING_FACT;
            }
        }
        for (int[] time : ParseUtil.timesIn(text)) {                                              // ②
            // "9시"는 09:00 도 21:00 도 될 수 있으므로 12시간 기준으로 맞춰 본다
            boolean known = shown.stream().anyMatch(shelter -> shelter.closesAt() != null
                    && shelter.closesAt().getHour() % 12 == time[0] % 12 && shelter.closesAt().getMinute() == time[1]);
            if (!known) {
                return LlmFailReason.UNKNOWN_FACT;
            }
        }
        for (int distance : ParseUtil.distancesIn(text)) {                                        // ③
            if (shown.stream().noneMatch(shelter -> shelter.distanceM() == distance)) {
                return LlmFailReason.UNKNOWN_FACT;
            }
        }
        Matcher place = PLACE_WORD.matcher(text);                                                 // ④
        while (place.find()) {
            String word = place.group();
            if (shown.stream().noneMatch(shelter -> shelter.name().replace(" ", "").contains(word))) {
                return LlmFailReason.UNKNOWN_FACT;
            }
        }
        return null;
    }

    /** 부르는 쪽이 LLM 결과 대신 템플릿·미상을 썼을 때 표시한다 */
    @Transactional
    public void markFallback(Long llmExecutionId) {
        llmExecutionRepository.findById(llmExecutionId).ifPresent(LlmExecution::markFallback);
    }

    // ───────────── 기록 ─────────────
    /** @param input LLM 에 실제로 보낸 글 (이미 전화번호를 가린 것). 보낸 것과 남긴 것이 같아야 나중에 따져 볼 수 있다 */
    private Long record(LlmUseCase useCase, Long sourceRecordId, Long caseId, Long runId, String input,
                        LlmClient.Result result, boolean formatOk, Boolean factOk) {
        return record(useCase, sourceRecordId, caseId, runId, input, result, formatOk, factOk, LlmFailReason.UNKNOWN_FACT);
    }

    /** @param factReason 사실 검사에 떨어졌을 때 남길 이유 (빠뜨림 MISSING_FACT / 없는 사실 UNKNOWN_FACT) */
    private Long record(LlmUseCase useCase, Long sourceRecordId, Long caseId, Long runId, String input,
                        LlmClient.Result result, boolean formatOk, Boolean factOk, LlmFailReason factReason) {
        LlmFailReason failReason = null;
        if (!result.ok()) {
            failReason = result.failReason() == null ? LlmFailReason.PARSE_ERROR : result.failReason();
        } else if (!formatOk) {
            failReason = LlmFailReason.PARSE_ERROR;
        } else if (Boolean.FALSE.equals(factOk)) {
            failReason = factReason == null ? LlmFailReason.UNKNOWN_FACT : factReason;
        }
        LlmExecution execution = LlmExecution.builder()
                .sourceRecordId(sourceRecordId)
                .caseId(caseId)
                .runId(runId)
                .useCase(useCase)
                .modelName(result.model())
                .promptVersion(PROMPT_VERSION)
                .inputMasked(input)
                .rawOutput(result.text())
                .formatCheck(formatOk)
                .factCheck(factOk)
                .failReason(failReason)
                .fallbackApplied(failReason != null)
                .latencyMs(result.latencyMs())
                .executedAt(LocalDateTime.now())
                .build();
        llmExecutionRepository.save(execution);
        return execution.getLlmExecutionId();
    }

    /** LLM 답(글자)을 JSON 으로 읽는다. JSON 이 아니면 null */
    private JsonNode readJson(String text) {
        try {
            return objectMapper.readTree(LlmClient.stripFence(text));
        } catch (Exception e) {
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
