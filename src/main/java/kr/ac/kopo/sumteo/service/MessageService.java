package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.GuidanceMode;
import kr.ac.kopo.sumteo.constant.LlmUseCase;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.Origin;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.dto.message.ComposeMessageRequestDto;
import kr.ac.kopo.sumteo.dto.message.ComposeMessageResponseDto;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * F8 안내문(LLM③) · F12 2차 알림 문장 · 해제 안내 문장.
 *
 * 순서: ① 기본 문장(템플릿)을 항상 먼저 만든다 → ② LLM 이 켜져 있으면 "사실"만 주고 문장을 받는다
 *       → ③ 받은 문장을 검사한다 (쉼터 이름·마감 시각이 그대로 있는가, 준 적 없는 장소·시각·거리가 섞이지 않았는가)
 *       → 검사에 떨어지면 ①의 기본 문장을 쓴다.
 * 그래서 LLM 이 꺼져 있거나 이상한 답을 해도 안내는 항상 나간다. 어느 쪽 문장이 나갔는지는 origin(RULE/LLM)으로 남는다.
 *
 * ★ 이 클래스에는 @Transactional 이 없다. 일부러다.
 *   LLM 은 바깥 서버라서 답이 몇 초씩 걸릴 수 있다. 그동안 DB 트랜잭션(잠금 · 연결)을 잡고 있으면 안 되므로,
 *   compose() 는 DB 를 직접 읽지 않고 미리 읽어 둔 값 묶음(Facts)만 받는다.
 *   Facts 는 GuidanceCaseService 가 트랜잭션 안에서 만들고, LLM 호출 기록(llm_execution)은 LlmService 가 호출이 끝난 뒤 저장한다.
 */
@Service
@RequiredArgsConstructor
public class MessageService {

    /**
     * 문장을 만드는 데 필요한 값 묶음.
     * regionName 특보가 난 지역("남동구") · elderLabel 자녀 알림에 쓸 호칭("어머니") · selected 추천된 쉼터(가까운 순)
     * located 집 위치가 등록돼 추천을 돌렸는가 · token 부모님 문자에 붙일 링크 토큰
     */
    public record Facts(Long caseId, Long runId, RiskType riskType, SeverityCode severity, GuidanceMode mode,
                        String regionName, String elderLabel, List<RecommendationService.Selected> selected,
                        boolean located, String token) {
    }

    /** 만든 문장 1개. origin = RULE(기본 문장) / LLM, llmExecutionId = LLM 을 불렀으면 그 기록 번호 */
    public record Message(String text, Origin origin, Long llmExecutionId) {
    }

    private final LlmService llmService;
    private final GuidanceCaseService guidanceCaseService;
    private final WalkRouteService walkRouteService;

    @Value("${sumteo.app-base-url}")
    private String appBaseUrl;
    @Value("${sumteo.guidance.escalate-minutes}")
    private int escalateMinutes;   // 2차 알림 문장에 "○분 동안"이라고 적을 때 쓰는 값 (설정을 바꾸면 문장도 따라간다)

    public String webLink(String token) {
        return appBaseUrl.replaceAll("/$", "") + "/w/" + token;
    }

    /**
     * @param audience ELDER(부모님 문자) / GUARDIAN(자녀 알림)
     * @param type     FIRST(1차) / ESCALATION(미열람 2차) / LIFTED(해제)
     */
    public Message compose(Facts input, RecipientType audience, NotificationType type) {
        Facts facts = audience == RecipientType.GUARDIAN && type == NotificationType.FIRST ? withWalk(input) : input;
        RiskType riskType = facts.riskType();
        String risk = riskType.getKo() + " " + facts.severity().getKo();   // "폭염 경보", "미세먼지 나쁨"
        // 지도 링크는 부모님 문자에만 붙는다 (해제 문자에는 없다)
        String link = audience == RecipientType.ELDER && type != NotificationType.LIFTED && facts.token() != null
                ? webLink(facts.token()) : null;
        String template = template(facts, audience, type, risk, link);
        // 조건부 안내(운영시간 모름 · 회원제 경로당)는 주의 문구가 빠지면 안 되므로 LLM 에 맡기지 않고 기본 문장을 쓴다
        boolean conditional = !facts.selected().isEmpty() && facts.selected().get(0).conditional();
        // 집 위치가 없어 추천을 돌리지 못한 안내도 "위치를 등록해 주세요"가 빠지면 안 되므로 기본 문장을 쓴다
        boolean noLocation = facts.mode() == GuidanceMode.SHELTER && !facts.located() && type == NotificationType.FIRST;
        if (!llmService.enabled() || type == NotificationType.LIFTED || noLocation || (conditional && type == NotificationType.FIRST)) {
            return new Message(template, Origin.RULE, null);
        }

        // LLM 에 주는 사실. 이 밖의 장소·시각·수치는 쓰지 못하게 한다. 부모님 호칭·전화번호·집 좌표는 주지 않는다 (개인정보)
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("region", facts.regionName());
        given.put("risk", risk);
        given.put("type", type.name());
        boolean withShelter = facts.mode() == GuidanceMode.SHELTER && type == NotificationType.FIRST && !facts.selected().isEmpty();
        // 문장에는 가장 가까운 한 곳만 적는다 (기본 문장과 같다). 부모님 문자는 90자라 세 곳을 다 적으라고 하면
        // LLM 이 한두 곳을 빼먹어 검사에 떨어졌다 → 나머지는 "그 밖에 N곳"으로만 알리고, 전부는 링크의 지도에 나온다
        List<RecommendationService.Selected> shown = !withShelter ? List.of() : facts.selected().subList(0, 1);
        Map<String, Object> nearest = new LinkedHashMap<>();
        if (withShelter) {
            RecommendationService.Selected s = shown.get(0);
            nearest.put("name", s.name());
            nearest.put("closes", TextUtil.koTime(s.closesAt()));
            nearest.put("distance_m", s.distanceM());
            if (audience == RecipientType.GUARDIAN && s.walkMinutes() != null) {
                nearest.put("walk_minutes", s.walkMinutes());
            }
        }
        if (audience == RecipientType.ELDER) {
            if (withShelter) {
                given.put("nearest_shelter", nearest);
                if (facts.selected().size() > 1) {
                    given.put("more_count", facts.selected().size() - 1);
                }
            }
            given.put("advice", riskType.getAdvice());
        } else {
            if (withShelter) {
                given.put("nearest_shelter", nearest);
            }
            given.put("situation", type == NotificationType.ESCALATION ? "부모님이 안내를 아직 열지 않음" : "부모님께 안내 문자가 함께 발송됨");
            given.put("ask", "확인 전화 한 번 부탁");
        }

        LlmUseCase useCase = type == NotificationType.ESCALATION ? LlmUseCase.MESSAGE_ESCALATION : LlmUseCase.MESSAGE_FIRST;
        // shown = 문장에 적어도 되는 쉼터. LlmService 가 받은 문장을 다시 읽어 이 밖의 장소·시각·거리가 있으면 떨어뜨린다
        LlmService.Exec exec = llmService.composeMessage(facts.caseId(), facts.runId(), useCase, audience, given, shown);
        if (!exec.ok()) {
            return new Message(template, Origin.RULE, exec.id());   // 형식 오류 · 없는 사실 · 시간 초과 → 기본 문장 (규칙 11)
        }
        String text = exec.text().startsWith("[숨터]") ? exec.text() : "[숨터] " + exec.text();   // 보낸 곳 표시는 코드가 붙인다
        if (link != null && !text.contains(link)) {                                              // 링크도 LLM 에 맡기지 않는다
            text = text.endsWith("지도 보기 ▶") ? text + " " + link : text + "\n지도 보기 ▶ " + link;
        }
        return new Message(text, Origin.LLM, exec.id());
    }

    // ───────────── 기본 문장 (템플릿) ─────────────
    /**
     * 자녀 알림에 적는 "가장 가까운 쉼터까지 거리"를 실제 길 기준으로 바꾼다 (카카오 도보 경로, WalkRouteService).
     * 받았으면 그 쉼터의 거리를 길 거리로 바꾸고 걸어서 몇 분을 채운 사본을 돌려준다 → 기본 문장도, LLM 에 주는 사실도, 검사도 같은 값을 쓴다.
     * 못 받았으면 그대로(직선거리). compose() 는 트랜잭션 밖이라 여기서 바깥 API 를 불러도 DB 연결을 잡지 않는다.
     */
    private Facts withWalk(Facts facts) {
        if (facts.selected().isEmpty()) {
            return facts;
        }
        RecommendationService.Selected nearest = facts.selected().get(0);
        return walkRouteService.walkOf(facts.runId(), nearest.shelterId(), nearest.lat(), nearest.lng())
                .map(walk -> {
                    List<RecommendationService.Selected> selected = new ArrayList<>(facts.selected());
                    selected.set(0, nearest.withWalk(walk.distanceM(), walk.minutes()));
                    return new Facts(facts.caseId(), facts.runId(), facts.riskType(), facts.severity(), facts.mode(),
                            facts.regionName(), facts.elderLabel(), selected, facts.located(), facts.token());
                })
                .orElse(facts);
    }

    /** "약 302m" (직선) 또는 "걸어서 약 10분(길 따라 448m)" (길 기준을 받았을 때) */
    private static String howFar(RecommendationService.Selected s) {
        return s.walkMinutes() == null ? "약 " + s.distanceM() + "m" : "걸어서 약 " + s.walkMinutes() + "분(길 따라 " + s.distanceM() + "m)";
    }

    private String template(Facts facts, RecipientType audience, NotificationType type, String risk, String link) {
        RiskType riskType = facts.riskType();
        boolean shelterMode = facts.mode() == GuidanceMode.SHELTER;
        List<RecommendationService.Selected> selected = facts.selected();
        RecommendationService.Selected nearest = selected.isEmpty() ? null : selected.get(0);

        // ── 부모님 문자 ──
        if (audience == RecipientType.ELDER) {
            if (type == NotificationType.LIFTED) {
                return "[숨터] " + risk + TextUtil.josa(risk, "이", "가") + " 해제되었습니다. 평소처럼 지내셔도 됩니다.";
            }
            StringBuilder sb = new StringBuilder("[숨터] 오늘 ").append(risk).append(TextUtil.josa(risk, "이에요", "예요")).append(".");
            if (shelterMode) {
                if (nearest != null && nearest.conditional() && !nearest.memberOnly()) {
                    sb.append(" 집 가까이 ").append(nearest.name()).append(TextUtil.josa(nearest.name(), "이", "가"))
                            .append(" 있지만, 지금 열려 있는지는 확인되지 않았어요.");
                } else if (nearest != null && nearest.conditional()) {
                    sb.append(" 누구나 갈 수 있는 쉼터는 가까이에 없어요. 가까운 ").append(nearest.name()).append(TextUtil.josa(nearest.name(), "은", "는"))
                            .append(" 회원이 아니면 이용이 어려울 수 있어요.");
                } else if (nearest != null) {
                    sb.append(" 집 가까이 ").append(nearest.name()).append(TextUtil.josa(nearest.name(), "이", "가")).append(" ")
                            .append(TextUtil.koTime(nearest.closesAt())).append("까지 열어요.");
                    if (selected.size() > 1) {
                        sb.append(" 그 밖에 ").append(selected.size() - 1).append("곳이 더 있어요.");
                    }
                } else if (facts.located()) {
                    sb.append(" 지금 열려 있는 가까운 쉼터를 찾지 못했어요.");
                } else {
                    sb.append(" 아래 링크에서 '지금 내 위치로 찾기'를 누르시면 가까운 쉼터를 찾아 드려요.");   // 집 위치가 없어 추천을 돌리지 못함
                }
            }
            sb.append(" ").append(riskType.getAdvice());
            if (link != null) {
                sb.append("\n지도 보기 ▶ ").append(link);
            }
            return sb.toString();
        }

        // ── 자녀(보호자) 알림 ── 기획안 6-2 예시: 지역·특보 → 가까운 쉼터 → 확인 전화 부탁
        String who = facts.elderLabel() == null || facts.elderLabel().isBlank() ? "부모님" : facts.elderLabel();
        if (type == NotificationType.ESCALATION) {
            return "[숨터] " + who + "께서 " + escalateMinutes + "분 동안 안내를 열지 않으셨어요. 전화 한 번 부탁드려요.";
        }
        if (type == NotificationType.LIFTED) {
            return "[숨터] " + facts.regionName() + " " + risk + TextUtil.josa(risk, "이", "가") + " 해제되었어요.";
        }
        StringBuilder sb = new StringBuilder("[숨터] ").append(facts.regionName());
        if (riskType.hasShelter()) {
            sb.append("에 ").append(risk).append(TextUtil.josa(risk, "이", "가")).append(" 내렸어요.");   // "남동구에 폭염 경보가 내렸어요."
        } else {
            sb.append(" ").append(risk).append(TextUtil.josa(risk, "이에요", "예요")).append(".");        // "남동구 미세먼지 나쁨이에요."
        }
        if (shelterMode && nearest != null && nearest.conditional() && !nearest.memberOnly()) {
            sb.append(" ").append(who).append(" 댁에서 ").append(howFar(nearest)).append("인 ").append(nearest.name())
                    .append(TextUtil.josa(nearest.name(), "은", "는")).append(" 지금 열려 있는지 확인되지 않았어요.");
        } else if (shelterMode && nearest != null && nearest.conditional()) {
            sb.append(" ").append(who).append(" 댁 가까이에는 누구나 갈 수 있는 쉼터가 없어요. ").append(howFar(nearest)).append("인 ")
                    .append(nearest.name()).append(TextUtil.josa(nearest.name(), "은", "는")).append(" 회원이 아니면 이용이 어려울 수 있어요.");
        } else if (shelterMode && nearest != null) {
            sb.append(" ").append(who).append(" 댁에서 ").append(howFar(nearest)).append("인 ").append(nearest.name())
                    .append(TextUtil.josa(nearest.name(), "이", "가")).append(" ").append(TextUtil.koTime(nearest.closesAt())).append("까지 열어요.");
        } else if (shelterMode && facts.located()) {
            sb.append(" ").append(who).append(" 댁 가까이에는 지금 열려 있는 쉼터를 찾지 못했어요.");
        } else if (shelterMode) {
            sb.append(" 집 위치가 등록되지 않아 쉼터는 안내하지 못했어요. 부모님 정보에서 집 위치를 등록해 주세요.");
        }
        sb.append(" ").append(who).append("께 문자가 함께 갔으니 확인 전화 한 번 부탁드려요.");
        return sb.toString();
    }

    // ───────────── API 33: 안내문 미리보기 (보내지 않고 문장만) ─────────────
    public ComposeMessageResponseDto preview(ComposeMessageRequestDto request) {
        Facts facts = guidanceCaseService.findFacts(request.caseId());   // 읽기는 트랜잭션 안에서 (GuidanceCaseService)
        RecipientType audience = request.audience() == null ? RecipientType.ELDER : request.audience();
        NotificationType type = request.type() == null ? NotificationType.FIRST : request.type();
        Message message = compose(facts, audience, type);                // 문장 만들기는 트랜잭션 밖에서
        return new ComposeMessageResponseDto(message.text(), message.origin(), message.llmExecutionId(), facts.selected().size());
    }
}
