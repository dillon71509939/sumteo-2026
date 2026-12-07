package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.constant.RiskAction;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.dto.risk.IngestRiskEventResponseDto;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공공 API 에서 특보·대기질을 읽어 와 특보로 넣는다 (F5 의 두 번째 입구. 첫 번째는 관리자 버튼).
 * 인증키가 설정돼 있을 때만 스케줄러가 부른다. 읽어 온 뒤에는 관리자 버튼과 똑같이 GuidanceFlowService.ingestRisk 로 넘긴다.
 *
 * 해제는 "조회 결과에 더 이상 없음"으로 안다. 단, 조회로 들어온 특보만 그렇게 해제한다 —
 * 관리자가 직접 넣은 특보(시연용)는 조회 결과와 상관없이 관리자가 해제할 때까지 둔다.
 * 기상특보 · 대기질 응답은 실제 인증키로 받아 글자·항목 이름을 확인했다. 조회 → 발효 → 해제의 길 전체는 자동 점검이 가짜 포털 서버로 확인한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RiskPollService {

    /**
     * 지역 한 곳의 조회 대상 정보만 미리 꺼내 둔 것 (지연 로딩을 트랜잭션 밖에서 건드리지 않으려고).
     * code = 특보구역 코드 또는 측정소 이름 · name = 지역 이름 · wholeCity = 인천광역시 행인가(군·구가 아니라)
     */
    private record Target(Long regionId, String code, String name, boolean wholeCity) {
    }

    /** 특보 현황 글의 한 줄 "폭염경보 : 서울특별시, 인천광역시(옹진군 제외), …". 묶음 1 종류 · 2 단계 · 3 지역 목록 */
    private static final Pattern WARNING_LINE = Pattern.compile("(폭염|한파)\\s*(주의보|경보)\\s*:\\s*([^\\r\\n]*?)(?=\\s+o\\s|[\\r\\n]|$)");
    /** 지역 목록 속의 인천: "인천광역시" · "인천광역시(옹진군 제외)" · "인천광역시(강화군, 옹진군)". 묶음 1 = 괄호 안 */
    private static final Pattern INCHEON = Pattern.compile("인천(?:광역시)?\\s*(?:\\(([^)]*)\\))?");

    private final PublicDataClient publicDataClient;
    private final RegionRepository regionRepository;
    private final RiskEventService riskEventService;
    private final GuidanceFlowService guidanceFlowService;

    /**
     * 기상특보 현황(15000415). 응답의 t6 칸에 "o 특보종류 : 지역 목록" 이 한 줄씩 글로 들어 있다.
     * 한 줄씩 읽어 종류(폭염/한파)와 단계(주의보/경보)는 그 줄의 앞부분에서, 지역은 뒷부분에서 따로 읽는다
     * — 글 전체에서 낱말을 찾으면 다른 줄의 "풍랑경보"가 폭염의 단계로 잘못 읽힌다.
     * @return 새로 반영한 건수 (발효 · 격상 · 해제)
     */
    public int pollWeatherWarnings() {
        PublicDataClient.Fetched fetched;
        try {
            fetched = publicDataClient.weatherWarnings();
        } catch (RuntimeException e) {
            log.warn("[기상특보 조회 실패] {}", PublicDataClient.reasonOf(e));
            return 0;
        }
        String status = "";                                       // 항목이 없다 = 발효 중인 특보가 없다
        if (!fetched.items().isEmpty()) {
            Object t6 = fetched.items().get(0).get("t6");
            if (t6 == null) {
                String raw = fetched.rawJson();
                log.warn("[기상특보] 응답에 특보 현황(t6) 칸이 없습니다 — 응답 모양을 확인하세요. 이번 조회는 건너뜁니다. 받은 응답 앞부분: {}",
                        raw.substring(0, Math.min(300, raw.length())));
                return 0;                                         // 모양이 다르면 아무것도 바꾸지 않는다 (잘못 해제하지 않으려고)
            }
            status = String.valueOf(t6);
        }

        List<Target> targets = regionRepository.findByKmaAreaCodeIsNotNull().stream()
                .map(r -> new Target(r.getRegionId(), r.getKmaAreaCode(), r.getRegionName(), r.getParent() == null))
                .toList();
        int handled = 0;
        Set<String> inForce = new HashSet<>();                    // 지금 발효 중인 "지역번호:종류"

        // ── 발효 · 격상 ──
        Matcher line = WARNING_LINE.matcher(status);
        while (line.find()) {
            RiskType riskType = line.group(1).equals("폭염") ? RiskType.HEAT : RiskType.COLD;
            SeverityCode severity = line.group(2).equals("경보") ? SeverityCode.WARNING : SeverityCode.ADVISORY;
            for (Target target : targets) {
                if (!covers(line.group(3), target)) {
                    continue;
                }
                inForce.add(target.regionId() + ":" + riskType);
                Long sourceRecordId = riskEventService.storeRaw("KMA", "15000415", target.code() + ":" + riskType, line.group());
                if (isNew(guidanceFlowService.ingestRisk(target.regionId(), riskType, severity, false, sourceRecordId))) {
                    handled++;
                }
            }
        }

        // ── 해제: 현황에서 사라진 특보 ──
        for (Target target : targets) {
            for (RiskType riskType : List.of(RiskType.HEAT, RiskType.COLD)) {
                if (!inForce.contains(target.regionId() + ":" + riskType)
                        && riskEventService.isActiveFromPoll(target.regionId(), riskType)) {
                    guidanceFlowService.ingestRisk(target.regionId(), riskType, null, true, null);
                    handled++;
                }
            }
        }
        return handled;
    }

    /**
     * 특보 한 줄의 지역 목록이 이 조회 대상을 포함하는가.
     *   "인천광역시"                      → 인천 전부
     *   "인천광역시(옹진군 제외)"         → 인천광역시(본토) 예 · 강화군 예 · 옹진군 아니오
     *   "인천광역시(강화군, 옹진군)"      → 인천광역시(본토) 아니오 · 강화군 예 · 옹진군 예
     */
    private static boolean covers(String regions, Target target) {
        Matcher incheon = INCHEON.matcher(regions);
        if (!incheon.find()) {
            return false;
        }
        String inside = incheon.group(1);                         // 괄호 안. 괄호가 없으면 null
        if (inside == null) {
            return true;
        }
        boolean except = inside.contains("제외");
        if (target.wholeCity()) {
            return except;                                        // 괄호 안이 "제외 목록"일 때만 본토가 포함된다
        }
        boolean listed = inside.contains(target.name().replaceAll("[군구]$", ""));   // "강화군" → "강화" 로 찾는다
        return except != listed;                                  // 제외 목록에 있으면 아니오 · 포함 목록에 있으면 예
    }

    /**
     * 에어코리아(15073861). 군·구 대표 측정소의 PM10·PM2.5 등급 중 나쁜 쪽이 3(나쁨)·4(매우나쁨)이면 주의 안내.
     * 2 이하로 내려오면 해제 — 조회로 들어온 특보만.
     */
    public int pollAirQuality() {
        List<Target> targets = regionRepository.findByAirStationIdIsNotNull().stream()
                .map(r -> new Target(r.getRegionId(), r.getAirStationId(), r.getRegionName(), false))
                .toList();
        int handled = 0;
        for (Target target : targets) {
            try {
                PublicDataClient.Fetched fetched = publicDataClient.airQuality(target.code());
                if (fetched.items().isEmpty()) {
                    continue;
                }
                Map<String, Object> item = fetched.items().get(0);
                int grade = Math.max(grade(item.get("pm10Grade")), grade(item.get("pm25Grade")));
                if (grade == 0) {
                    continue;   // 측정값 없음(점검 중 등) → 판단하지 않는다
                }
                if (grade < 3) {                                  // 좋음 · 보통 → 해제할 것이 있으면 해제. 원문은 쌓지 않는다
                    if (riskEventService.isActiveFromPoll(target.regionId(), RiskType.PM)) {
                        guidanceFlowService.ingestRisk(target.regionId(), RiskType.PM, null, true, null);
                        handled++;
                    }
                    continue;
                }
                Long sourceRecordId = riskEventService.storeRaw("AIRKOREA", "15073861", target.code() + ":" + item.get("dataTime"), fetched.rawJson());
                SeverityCode severity = grade == 4 ? SeverityCode.VERY_BAD : SeverityCode.BAD;
                if (isNew(guidanceFlowService.ingestRisk(target.regionId(), RiskType.PM, severity, false, sourceRecordId))) {
                    handled++;
                }
            } catch (RuntimeException e) {
                log.warn("[에어코리아 조회 실패] {} {}", target.code(), PublicDataClient.reasonOf(e));
            }
        }
        return handled;
    }

    private static boolean isNew(IngestRiskEventResponseDto result) {
        return result.action() != RiskAction.DUPLICATE && result.action() != RiskAction.NOT_ACTIVE;
    }

    private static int grade(Object value) {
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
