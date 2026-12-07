package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.dto.recommendation.FindCoverageResponseDto;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.CoordinateStatus;
import kr.ac.kopo.sumteo.constant.DecisionCode;
import kr.ac.kopo.sumteo.constant.EligibilityCode;
import kr.ac.kopo.sumteo.constant.LocationSource;
import kr.ac.kopo.sumteo.constant.ReasonCode;
import kr.ac.kopo.sumteo.constant.RequestSource;
import kr.ac.kopo.sumteo.constant.ResultCode;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.CandidateEvaluation;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import kr.ac.kopo.sumteo.domain.Shelter;
import kr.ac.kopo.sumteo.dto.recommendation.CandidateResponseDto;
import kr.ac.kopo.sumteo.dto.recommendation.CreateRecommendationRequestDto;
import kr.ac.kopo.sumteo.dto.recommendation.CreateRecommendationResponseDto;
import kr.ac.kopo.sumteo.dto.recommendation.FindOneRecommendationResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.ElderException;
import kr.ac.kopo.sumteo.error.exception.RecommendationException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.repository.CandidateEvaluationRepository;
import kr.ac.kopo.sumteo.repository.ElderProfileRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.RecommendationRunRepository;
import kr.ac.kopo.sumteo.repository.ShelterRepository;
import kr.ac.kopo.sumteo.util.GeoUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * F7 쉼터 선택: 반경 안 · 지금 열림 · 회원제 아님 → 가까운 순 최대 3곳. 빠진 곳도 이유와 함께 남긴다(#13).
 * 그런 곳이 하나도 없으면 "조건부"로 안내한다 (아래 8): 먼저 누구나 이용 + 운영시간 모름, 그것도 없으면 회원제(경로당).
 *
 * 판정 순서 (위에서 걸리면 아래는 보지 않는다)
 *   1) 좌표 미확인(SUSPECT)       → UNVERIFIED / COORDINATE_SUSPECT
 *   2) 반경(360m) 밖              → EXCLUDED   / TOO_FAR
 *   3) 회원제(경로당 등)          → EXCLUDED   / MEMBER_ONLY
 *   4) 오늘 시간표 없음·확인필요  → UNVERIFIED / HOURS_UNKNOWN
 *   5) 지금 닫혀 있음             → EXCLUDED   / CLOSED_AT_WINDOW
 *   6) 이용 조건 미상             → UNVERIFIED / ELIGIBILITY_UNKNOWN
 *   6-2) 실제 길로 걸어서 20분 넘음 → EXCLUDED   / WALK_TOO_FAR (길 시간을 미리 받아 둔 곳만. 못 받았으면 직선거리 판정 그대로)
 *   7) 통과 → SELECTED (걷는 거리가 짧은 순 1~3위. 길 거리를 못 받은 곳은 직선거리 × 1.3 으로 견준다), 4번째부터 EXCLUDED / OVER_LIMIT.
 *      이미 고른 곳과 같은 장소(30m 안이거나 주소가 같음)는 EXCLUDED / SAME_PLACE — 같은 건물을 두 번 안내하지 않는다
 *   8) 7)이 한 곳도 없을 때만 조건부로 올린다 (가까운 순 1~3위). decision = SELECTED 이지만 reason_codes 가 남는다 = 조건부 안내.
 *      8-1) 4)에서 "운영시간 모름"이 된 곳 가운데 누구나 이용할 수 있는 곳 → reason_codes = HOURS_UNKNOWN.
 *           안내문과 화면은 "지금 열려 있는지는 확인되지 않았어요"를 함께 알린다.
 *      8-2) 8-1 도 없으면: 3)에서 빠진 회원제 가운데 "지금 닫힌 것이 확인된 곳"을 뺀 나머지 → MEMBER_ONLY(운영시간을 모르면 ,HOURS_UNKNOWN 도).
 *           "회원이 아니면 이용이 어려울 수 있어요"를 함께 알린다. 더 가깝더라도 회원제보다 누구나 들어갈 수 있는 곳이 먼저다.
 *      표·칸은 그대로다 (DDL 변경 없음).
 *
 * 미세먼지(PM)는 쉼터 없이 주의 안내만 하므로 이 서비스를 부르지 않는다 (guidance_case.mode = CAUTION).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationService {

    private static final int MAX_SELECTED = 3;

    /**
     * 추천된 쉼터 1곳 — 안내문에 넣을 사실(이름·거리·마감 시각).
     * conditional = 조건부로 안내하는 곳 (운영시간을 모르거나 회원제. closesAt 은 운영시간을 모르면 null)
     * memberOnly = 조건부 가운데 회원제(경로당)인 곳 → "회원이 아니면 이용이 어려울 수 있어요"
     * distanceM = 직선거리. 실제 길 기준 값을 받으면 MessageService 가 withWalk() 로 바꾼 사본을 쓴다 (walkMinutes 가 채워진 것 = 길 기준)
     * lat · lng = 쉼터 좌표 (길 거리를 물을 때 도착지로 쓴다. 안내문에는 넣지 않는다)
     */
    public record Selected(Long shelterId, String name, int distanceM, int rank, LocalTime closesAt, boolean conditional,
                           boolean memberOnly, double lat, double lng, Integer walkMinutes) {
        public Selected withWalk(int walkDistanceM, int minutes) {
            return new Selected(shelterId, name, walkDistanceM, rank, closesAt, conditional, memberOnly, lat, lng, minutes);
        }
    }

    /** 추천 1회의 결과 */
    public record Result(RecommendationRun run, List<Selected> selected) {
    }

    /** 판정 중에만 쓰는 메모: 쉼터 1곳을 어떻게 봤나 */
    private record Evaluation(Shelter shelter, int distanceM, DecisionCode decision, String reasons, LocalTime closes) {
        Evaluation(Shelter shelter, int distanceM, DecisionCode decision, ReasonCode reason, LocalTime closes) {
            this(shelter, distanceM, decision, reason == null ? null : reason.name(), closes);
        }

        boolean memberOnly() {
            return ReasonCode.MEMBER_ONLY.name().equals(reasons);
        }

        /** 누구나 이용할 수 있고 운영시간만 모르는 곳 (4번에서 "미확인"이 된 곳) */
        boolean openButHoursUnknown() {
            return ReasonCode.HOURS_UNKNOWN.name().equals(reasons) && shelter.getEligibilityCode() == EligibilityCode.OPEN;
        }
    }

    private final ShelterRepository shelterRepository;
    private final RecommendationRunRepository recommendationRunRepository;
    private final CandidateEvaluationRepository candidateEvaluationRepository;
    private final ElderProfileRepository elderProfileRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;
    private final ShelterScheduleService shelterScheduleService;
    private final CareLinkService careLinkService;
    private final WalkRouteService walkRouteService;

    @Value("${sumteo.recommend.radius-m}")
    private int radiusM;
    @Value("${sumteo.recommend.max-walk-minutes}")
    private int maxWalkMinutes;
    @Value("${sumteo.demo.mode}")
    private boolean demoMode;
    @Value("${sumteo.demo.recommend-time}")
    private String demoRecommendTime;

    /**
     * 추천 판정에 쓰는 "지금". 실운영은 항상 실제 시각.
     * 시연 모드에서 recommend-time 을 주면 그 시각으로 본다 (밤에 시연해도 낮처럼 보이게).
     */
    private LocalDateTime now() {
        LocalDateTime real = LocalDateTime.now();
        if (demoMode && demoRecommendTime != null && !demoRecommendTime.isBlank()) {
            return real.toLocalDate().atTime(LocalTime.parse(demoRecommendTime.trim()));
        }
        return real;
    }

    // =====================================================================================
    // 추천 실행
    // =====================================================================================
    /**
     * 출발 위치에서 직선 반경 안에 있는 쉼터들 — 추천을 돌리기 전에 길 시간을 미리 물어볼 대상 (WalkRouteService.warm).
     * @param riskType null 이면 무더위 · 한파 둘 다
     */
    public List<WalkRouteService.Target> near(double lat, double lng, RiskType riskType) {
        List<ShelterType> types = riskType == null ? List.of(ShelterType.HEAT, ShelterType.COLD)
                : List.of(riskType == RiskType.COLD ? ShelterType.COLD : ShelterType.HEAT);
        List<WalkRouteService.Target> targets = new ArrayList<>();
        for (ShelterType type : types) {
            for (Shelter shelter : shelterRepository.findByActiveTrueAndShelterType(type)) {
                double shelterLat = shelter.getLatitude().doubleValue(), shelterLng = shelter.getLongitude().doubleValue();
                if (GeoUtil.distanceM(lat, lng, shelterLat, shelterLng) <= radiusM) {
                    targets.add(new WalkRouteService.Target(shelter.getShelterId(), shelterLat, shelterLng));
                }
            }
        }
        return targets;
    }

    /** 미리보기 요청의 출발 좌표: 요청에 있으면 그것, 없으면 등록된 집 위치. 정할 수 없으면 null (그때는 save() 가 오류를 낸다) */
    public double[] startOf(JwtPrincipal loginUser, CreateRecommendationRequestDto request) {
        if (request.lat() != null && request.lng() != null) {
            return new double[]{request.lat(), request.lng()};
        }
        careLinkService.checkAccess(loginUser, request.elderId());
        return elderProfileRepository.findById(request.elderId()).filter(ElderProfile::hasLocation)
                .map(elder -> new double[]{elder.getRegisteredLat().doubleValue(), elder.getRegisteredLng().doubleValue()}).orElse(null);
    }

    /**
     * 추천을 한 번 돌리고 recommendation_run 1행 + candidate_evaluation N행을 저장한다.
     * @param caseId        안내에 딸린 추천이면 그 번호. 앱 미리보기면 null
     * @param eventRevision 특보 버전 (미리보기면 null)
     * @param warning       경보 단계인가 — 연장 운영시간을 적용할지
     */
    @Transactional
    public Result run(Long elderId, Long caseId, Long queryRegionId, RequestSource requestSource, LocationSource locationSource,
                      double lat, double lng, Integer accuracyM, Integer eventRevision, RiskType riskType, boolean warning) {
        LocalDateTime now = now();
        ShelterType shelterType = riskType == RiskType.COLD ? ShelterType.COLD : ShelterType.HEAT;

        // ① 후보마다 판정. 인천 범위라 한 종류에 천여 곳 → 전부 읽어 자바에서 거리를 잰다 (계산은 반올림 전 좌표로 — 규칙 9)
        List<Evaluation> evaluations = new ArrayList<>();
        for (Shelter shelter : shelterRepository.findByActiveTrueAndShelterType(shelterType)) {
            int distance = GeoUtil.distanceM(lat, lng, shelter.getLatitude().doubleValue(), shelter.getLongitude().doubleValue());
            if (distance > radiusM * 5) {
                continue;   // 1.8km 밖은 후보로 기록하지 않는다
            }
            evaluations.add(evaluate(shelter, distance, now, riskType, warning));
        }
        evaluations.sort(Comparator.comparingInt(Evaluation::distanceM));

        // ①-1 직선으로는 360m 안이어도 길이 돌아가서 걸어서 20분이 넘는 곳은 뺀다 (실서버에서 직선 193m · 길 642m · 14분인 곳이 나왔다).
        //   길 시간은 추천 전에 트랜잭션 밖에서 받아 둔 값만 본다 (WalkRouteService.warm). 받아 둔 값이 없으면 건드리지 않는다
        evaluations.replaceAll(e -> {
            boolean inPlay = e.decision() == DecisionCode.SELECTED || e.openButHoursUnknown() || e.memberOnly();
            boolean tooLong = inPlay && walkRouteService.known(lat, lng, e.shelter().getShelterId())
                    .map(walk -> walk.minutes() > maxWalkMinutes).orElse(false);
            return tooLong ? new Evaluation(e.shelter(), e.distanceM(), DecisionCode.EXCLUDED, ReasonCode.WALK_TOO_FAR, null) : e;
        });

        // 순서는 "걷는 거리"가 짧은 순: 길 거리를 받아 둔 곳은 그 값, 못 받은 곳은 직선거리 × 1.3 (화면의 어림과 같은 비율).
        //   직선으로는 더 가까워도 길이 돌아가는 곳이 1순위가 되지 않게 한다 (실서버: 직선 42m 인 곳이 길로는 325m 였다)
        evaluations.sort(Comparator.comparingInt((Evaluation e) -> walkRouteService.known(lat, lng, e.shelter().getShelterId())
                .map(WalkRouteService.Walk::distanceM).orElse((int) Math.round(e.distanceM() * 1.3))));

        // ①-2 바로 추천할 곳이 하나도 없으면 조건부로 올린다 (판정 순서 8)
        //   먼저: 누구나 이용 + 운영시간만 모르는 곳 ("열려 있는지 확인되지 않았어요")
        //   그것도 없으면: 회원제 경로당 ("회원이 아니면 이용이 어려울 수 있어요")
        if (evaluations.stream().noneMatch(e -> e.decision() == DecisionCode.SELECTED)) {
            if (evaluations.stream().anyMatch(Evaluation::openButHoursUnknown)) {
                evaluations.replaceAll(e -> e.openButHoursUnknown()
                        ? new Evaluation(e.shelter(), e.distanceM(), DecisionCode.SELECTED, e.reasons(), null) : e);
            } else {
                evaluations.replaceAll(e -> e.memberOnly() ? conditional(e, now, riskType, warning) : e);
            }
        }

        // ② 결과 코드: 추천 있음 FOUND / 추천은 없고 "미확인"이 있음 DATA_UNKNOWN / 아무것도 없음 NONE
        boolean anySelected = evaluations.stream().anyMatch(e -> e.decision() == DecisionCode.SELECTED);
        boolean anyUnverified = evaluations.stream().anyMatch(e -> e.decision() == DecisionCode.UNVERIFIED);
        ResultCode resultCode = anySelected ? ResultCode.FOUND : anyUnverified ? ResultCode.DATA_UNKNOWN : ResultCode.NONE;

        // ③ 저장. 조회 좌표는 소수 3자리로 줄여서 (규칙 9)
        RecommendationRun run = RecommendationRun.builder()
                .elderId(elderId)
                .caseId(caseId)
                .queryRegionId(queryRegionId)
                .requestSource(requestSource)
                .locationSource(locationSource)
                .queryLat(GeoUtil.round3(lat))
                .queryLng(GeoUtil.round3(lng))
                .accuracyM(accuracyM)
                .eventRevision(eventRevision)
                .resultCode(resultCode)
                .evaluatedAt(LocalDateTime.now())
                .build();
        recommendationRunRepository.save(run);
        walkRouteService.remember(run.getRunId(), lat, lng);   // 걸어서 몇 분(실제 길)을 계산할 출발 좌표 — 메모리에만 잠깐

        List<Selected> selected = new ArrayList<>();
        List<Shelter> pickedPlaces = new ArrayList<>();
        int rank = 0;
        for (Evaluation e : evaluations) {   // 가까운 순으로 돌면서 통과한 곳에 1·2·3위를 준다
            Integer rankNo = null;
            DecisionCode decision = e.decision();
            String reasons = e.reasons();
            if (decision == DecisionCode.SELECTED && pickedPlaces.stream().anyMatch(p -> samePlace(p, e.shelter()))) {
                // 공공데이터에 같은 건물이 이름만 달리해 두 번 올라오는 일이 있다 ("신한은행인천영업부금융센터" · "(신한은행)인천영업부금융센터지점").
                // 같은 곳을 2위 · 3위로 또 안내하면 자리가 낭비되므로, 먼저 고른 쪽만 남긴다
                decision = DecisionCode.EXCLUDED;
                reasons = ReasonCode.SAME_PLACE.name();
            }
            if (decision == DecisionCode.SELECTED) {
                if (rank < MAX_SELECTED) {
                    rankNo = ++rank;
                    pickedPlaces.add(e.shelter());
                    selected.add(new Selected(e.shelter().getShelterId(), e.shelter().getShelterName(), e.distanceM(), rankNo, e.closes(), reasons != null,
                            reasons != null && reasons.contains(ReasonCode.MEMBER_ONLY.name()),
                            e.shelter().getLatitude().doubleValue(), e.shelter().getLongitude().doubleValue(), null));
                } else {
                    decision = DecisionCode.EXCLUDED;
                    reasons = reasons == null ? ReasonCode.OVER_LIMIT.name() : reasons;   // 조건부로 올리려던 4번째부터는 원래 사유(MEMBER_ONLY)로 남긴다
                }
            }
            candidateEvaluationRepository.save(CandidateEvaluation.builder()
                    .runId(run.getRunId())
                    .shelter(e.shelter())
                    .rankNo(rankNo)
                    .decisionCode(decision)
                    .distanceM(e.distanceM())
                    .reasonCodes(reasons)
                    .build());
        }
        return new Result(run, selected);
    }

    /** 같은 장소인가: 서로 30m 안이거나, 괄호와 띄어쓰기를 뺀 주소가 같다 */
    private static boolean samePlace(Shelter a, Shelter b) {
        if (GeoUtil.distanceM(a.getLatitude().doubleValue(), a.getLongitude().doubleValue(),
                b.getLatitude().doubleValue(), b.getLongitude().doubleValue()) <= 30) {
            return true;
        }
        String x = plainAddress(a.getAddress()), y = plainAddress(b.getAddress());
        return !x.isEmpty() && x.equals(y);
    }

    private static String plainAddress(String address) {
        return address == null ? "" : address.replaceAll("\\([^)]*\\)", "").replaceAll("\\s+", "");
    }

    /** 쉼터 1곳 판정 — 클래스 설명의 1)~7) 순서 그대로 */
    private Evaluation evaluate(Shelter shelter, int distance, LocalDateTime now, RiskType riskType, boolean warning) {
        if (shelter.getCoordinateStatus() == CoordinateStatus.SUSPECT) {
            return new Evaluation(shelter, distance, DecisionCode.UNVERIFIED, ReasonCode.COORDINATE_SUSPECT, null);
        }
        if (distance > radiusM) {
            return new Evaluation(shelter, distance, DecisionCode.EXCLUDED, ReasonCode.TOO_FAR, null);
        }
        if (shelter.getEligibilityCode() == EligibilityCode.MEMBER_ONLY) {
            return new Evaluation(shelter, distance, DecisionCode.EXCLUDED, ReasonCode.MEMBER_ONLY, null);
        }
        ShelterScheduleService.Hours hours = shelterScheduleService.hours(shelter.getShelterId(), now.toLocalDate(), riskType, warning);
        if (!hours.known()) {
            return new Evaluation(shelter, distance, DecisionCode.UNVERIFIED, ReasonCode.HOURS_UNKNOWN, null);
        }
        if (!hours.openAt(now.toLocalTime())) {
            return new Evaluation(shelter, distance, DecisionCode.EXCLUDED, ReasonCode.CLOSED_AT_WINDOW, null);
        }
        if (shelter.getEligibilityCode() == EligibilityCode.UNKNOWN) {
            return new Evaluation(shelter, distance, DecisionCode.UNVERIFIED, ReasonCode.ELIGIBILITY_UNKNOWN, null);
        }
        return new Evaluation(shelter, distance, DecisionCode.SELECTED, (String) null, hours.closes());
    }

    /** 회원제라 빠진 곳을 조건부 추천으로 바꾼다. 지금 닫힌 것이 확인된 곳은 그대로 둔다 */
    private Evaluation conditional(Evaluation e, LocalDateTime now, RiskType riskType, boolean warning) {
        ShelterScheduleService.Hours hours = shelterScheduleService.hours(e.shelter().getShelterId(), now.toLocalDate(), riskType, warning);
        if (hours.known() && !hours.openAt(now.toLocalTime())) {
            return e;
        }
        String reasons = hours.known() ? ReasonCode.MEMBER_ONLY.name() : ReasonCode.MEMBER_ONLY.name() + "," + ReasonCode.HOURS_UNKNOWN.name();
        return new Evaluation(e.shelter(), e.distanceM(), DecisionCode.SELECTED, reasons, hours.known() ? hours.closes() : null);
    }

    // =====================================================================================
    // 저장된 추천 읽기
    // =====================================================================================
    /**
     * 추천 1회의 후보 목록 (화면용). 추천된 곳 먼저(1·2·3위), 그 다음 가까운 순.
     * 추천된 곳에는 그 날의 마감 시각을 붙인다 — 추천 때와 같은 hours() 로 계산하므로 문자·지도·앱의 시각이 서로 같다.
     */
    public List<CandidateResponseDto> candidatesOf(RecommendationRun run) {
        // 안내에 딸린 추천이면 그 특보의 종류·단계로, 미리보기면 쉼터 종류로 연장 여부를 정한다
        GuidanceCase guidanceCase = run.getCaseId() == null ? null : guidanceCaseRepository.findById(run.getCaseId()).orElse(null);
        boolean warning = guidanceCase != null && guidanceCase.getRiskEvent().getSeverityCode() == SeverityCode.WARNING;

        List<CandidateResponseDto> candidates = new ArrayList<>();
        for (CandidateEvaluation evaluation : candidateEvaluationRepository.findAllByRunId(run.getRunId())) {
            LocalTime closesAt = null;
            if (evaluation.getDecisionCode() == DecisionCode.SELECTED) {
                Shelter shelter = evaluation.getShelter();
                RiskType riskType = guidanceCase != null ? guidanceCase.getRiskEvent().getRiskType()
                        : shelter.getShelterType() == ShelterType.COLD ? RiskType.COLD : RiskType.HEAT;
                ShelterScheduleService.Hours hours = shelterScheduleService.hours(
                        shelter.getShelterId(), run.getEvaluatedAt().toLocalDate(), riskType, warning);
                closesAt = hours.known() ? hours.closes() : null;
            }
            candidates.add(new CandidateResponseDto(evaluation, closesAt));
        }
        candidates.sort(Comparator
                .comparing((CandidateResponseDto c) -> c.getRankNo() == null ? Integer.MAX_VALUE : c.getRankNo())
                .thenComparing(CandidateResponseDto::getDistanceM));
        return candidates;
    }

    /** 후보 중 추천된 곳만 (부모님 지도) */
    public List<CandidateResponseDto> selectedCandidatesOf(RecommendationRun run) {
        return candidatesOf(run).stream()
                .filter(c -> c.getDecisionCode() == DecisionCode.SELECTED)
                .toList();
    }

    /** 저장된 추천에서 추천된 곳을 안내문용 값으로 (안내문 미리보기) */
    public List<Selected> selectedOf(RecommendationRun run) {
        return selectedCandidatesOf(run).stream()
                .map(c -> new Selected(c.getShelterId(), c.getShelterName(), c.getDistanceM(), c.getRankNo(), c.getClosesAt(), c.isConditional(), c.isMemberOnly(),
                        c.getLatitude().doubleValue(), c.getLongitude().doubleValue(), null))
                .toList();
    }

    // =====================================================================================
    // API 31 · 32
    // =====================================================================================
    /** 보호자 앱의 "지금 추천 미리보기". 특보가 없어도 지금 시각 기준으로 돌려 볼 수 있다. 좌표를 안 주면 등록된 집 위치 */
    @Transactional
    public CreateRecommendationResponseDto save(JwtPrincipal loginUser, CreateRecommendationRequestDto request) {
        RiskType riskType = request.riskType() == null ? RiskType.HEAT : request.riskType();
        if (!riskType.hasShelter()) {
            throw new RecommendationException(ErrorCode.NO_SHELTER_FOR_RISK_TYPE);
        }
        careLinkService.checkAccess(loginUser, request.elderId());
        ElderProfile elder = elderProfileRepository.findById(request.elderId())
                .orElseThrow(() -> new ElderException(ErrorCode.NOT_FOUND_ELDER));

        Double lat = request.lat(), lng = request.lng();
        LocationSource locationSource = LocationSource.WEB;
        if (lat == null || lng == null) {
            if (!elder.hasLocation()) {
                throw new RecommendationException(ErrorCode.NO_REGISTERED_LOCATION);
            }
            lat = elder.getRegisteredLat().doubleValue();
            lng = elder.getRegisteredLng().doubleValue();
            locationSource = LocationSource.REGISTERED;
        }
        if (!GeoUtil.inKorea(lat, lng)) {
            throw new RecommendationException(ErrorCode.INVALID_COORDINATE);
        }
        Result result = run(elder.getElderId(), null, elder.getRegion().getRegionId(), RequestSource.WEB, locationSource,
                lat, lng, null, null, riskType, false);
        return new CreateRecommendationResponseDto(result.run().getRunId(), result.run().getResultCode(), candidatesOf(result.run()));
    }

    /**
     * 부모님 댁 근처에 안내할 수 있는 쉼터가 평소에 얼마나 있는가 (보호자 첫 화면).
     * 추천 판정(evaluate)에서 "지금 열려 있는가"만 뺀 것이다 — 시각과 상관없는 조건(거리 · 좌표 · 이용 대상 · 운영시간을 아는가)만 본다.
     * 추천 기록(recommendation_run)은 남기지 않는다.
     */
    /** 평소 카드도 추천과 같은 길 시간을 쓰도록, 컨트롤러가 미리 받아 둘 출발점(등록된 집 위치). 위치가 없으면 null */
    public double[] coverageStart(JwtPrincipal loginUser, Long elderId) {
        careLinkService.checkAccess(loginUser, elderId);
        return elderProfileRepository.findById(elderId).filter(ElderProfile::hasLocation)
                .map(e -> new double[]{e.getRegisteredLat().doubleValue(), e.getRegisteredLng().doubleValue()}).orElse(null);
    }

    public FindCoverageResponseDto findCoverage(JwtPrincipal loginUser, Long elderId) {
        careLinkService.checkAccess(loginUser, elderId);
        ElderProfile elder = elderProfileRepository.findById(elderId).orElseThrow(() -> new ElderException(ErrorCode.NOT_FOUND_ELDER));
        if (!elder.hasLocation()) {
            return new FindCoverageResponseDto(false, radiusM, null, null);
        }
        double lat = elder.getRegisteredLat().doubleValue(), lng = elder.getRegisteredLng().doubleValue();
        return new FindCoverageResponseDto(true, radiusM, coverageOf(ShelterType.HEAT, lat, lng), coverageOf(ShelterType.COLD, lat, lng));
    }

    private FindCoverageResponseDto.Kind coverageOf(ShelterType shelterType, double lat, double lng) {
        int direct = 0, conditional = 0;
        Shelter nearestDirect = null, nearestConditional = null;
        int nearestDirectWalk = Integer.MAX_VALUE, nearestConditionalWalk = Integer.MAX_VALUE;
        for (Shelter shelter : shelterRepository.findByActiveTrueAndShelterType(shelterType)) {
            if (shelter.getCoordinateStatus() == CoordinateStatus.SUSPECT) {
                continue;
            }
            int distance = GeoUtil.distanceM(lat, lng, shelter.getLatitude().doubleValue(), shelter.getLongitude().doubleValue());
            if (distance > radiusM) {
                continue;
            }
            // "가장 가까운 곳"은 추천 순서와 같은 기준으로 고른다: 걷는 거리(길 거리를 받아 둔 곳은 그 값, 아니면 직선 × 1.3).
            //   직선거리로 고르면 이 카드와 특보 때 문자가 서로 다른 쉼터를 "가장 가깝다"고 한다 (실서버: 직선 42m · 길 325m 인 곳)
            int walk = walkRouteService.known(lat, lng, shelter.getShelterId())
                    .map(WalkRouteService.Walk::distanceM).orElse((int) Math.round(distance * 1.3));
            boolean open = shelter.getEligibilityCode() == EligibilityCode.OPEN;
            boolean hoursKnown = shelter.getHoursStatus() != HoursStatus.UNKNOWN;
            if (open && hoursKnown) {
                direct++;
                if (walk < nearestDirectWalk) {
                    nearestDirectWalk = walk;
                    nearestDirect = shelter;
                }
            } else if (open || shelter.getEligibilityCode() == EligibilityCode.MEMBER_ONLY) {
                conditional++;
                if (walk < nearestConditionalWalk) {
                    nearestConditionalWalk = walk;
                    nearestConditional = shelter;
                }
            }
        }
        Shelter nearest = nearestDirect != null ? nearestDirect : nearestConditional;
        if (nearest == null) {
            return new FindCoverageResponseDto.Kind(direct, conditional, null, null, null);
        }
        int straight = GeoUtil.distanceM(lat, lng, nearest.getLatitude().doubleValue(), nearest.getLongitude().doubleValue());
        Integer minutes = walkRouteService.known(lat, lng, nearest.getShelterId()).map(WalkRouteService.Walk::minutes).orElse(null);
        return new FindCoverageResponseDto.Kind(direct, conditional, nearest.getShelterName(), straight, minutes);
    }

    public FindOneRecommendationResponseDto findOne(JwtPrincipal loginUser, Long runId) {
        RecommendationRun run = recommendationRunRepository.findById(runId)
                .orElseThrow(() -> new RecommendationException(ErrorCode.NOT_FOUND_RECOMMENDATION));
        careLinkService.checkAccess(loginUser, run.getElderId());
        return new FindOneRecommendationResponseDto(run, candidatesOf(run));
    }
}
