package kr.ac.kopo.sumteo.dto.recommendation;

import kr.ac.kopo.sumteo.constant.*;
import kr.ac.kopo.sumteo.domain.CandidateEvaluation;
import kr.ac.kopo.sumteo.domain.Shelter;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 후보 쉼터 한 곳의 판정 결과 (앱 미리보기 · 안내 상세 · 부모님 지도가 모두 이 모양을 쓴다).
 * 추천된 곳(SELECTED)에만 rankNo(1~3)와 closesAt(오늘 마감 시각)이 들어 있다.
 * walkDistanceM · walkMinutes = 실제 길 기준 거리와 걸어서 몇 분(카카오 도보 경로). 못 받았으면 null → 화면이 직선거리로 어림한다.
 * conditional = 조건부로 안내하는 곳 (바로 추천할 곳이 없어서 올린 곳). closesAt 은 운영시간을 모르면 null.
 *   memberOnly = false → 누구나 이용 + 운영시간 모름 ("지금 열려 있는지는 확인되지 않았어요")
 *   memberOnly = true  → 회원제 경로당 ("회원이 아니면 이용이 어려울 수 있어요")
 */
@Getter
public class CandidateResponseDto {
    private final Integer rankNo;
    private final DecisionCode decisionCode;
    private final Integer distanceM;
    private final String reasonCodes;
    private final Long shelterId;
    private final String shelterName;
    private final String address;
    private final BigDecimal latitude;
    private final BigDecimal longitude;
    private final ShelterType shelterType;
    private final EligibilityCode eligibilityCode;
    private final HoursStatus hoursStatus;
    private final LocalTime closesAt;
    private final boolean conditional;
    private final boolean memberOnly;
    private final Long runId;
    private Integer walkDistanceM;
    private Integer walkMinutes;

    public CandidateResponseDto(CandidateEvaluation evaluation, LocalTime closesAt) {
        Shelter shelter = evaluation.getShelter();
        this.rankNo = evaluation.getRankNo();
        this.decisionCode = evaluation.getDecisionCode();
        this.distanceM = evaluation.getDistanceM();
        this.reasonCodes = evaluation.getReasonCodes();
        this.shelterId = shelter.getShelterId();
        this.shelterName = shelter.getShelterName();
        this.address = shelter.getAddress();
        this.latitude = shelter.getLatitude();
        this.longitude = shelter.getLongitude();
        this.shelterType = shelter.getShelterType();
        this.eligibilityCode = shelter.getEligibilityCode();
        this.hoursStatus = shelter.getHoursStatus();
        this.closesAt = closesAt;
        this.conditional = this.decisionCode == DecisionCode.SELECTED && this.reasonCodes != null;
        this.memberOnly = this.conditional && this.reasonCodes.contains("MEMBER_ONLY");
        this.runId = evaluation.getRunId();
    }

    /** WalkRouteService 가 길 거리 · 시간을 받았을 때 채운다 */
    public void applyWalk(int distanceM, int minutes) {
        this.walkDistanceM = distanceM;
        this.walkMinutes = minutes;
    }
}
