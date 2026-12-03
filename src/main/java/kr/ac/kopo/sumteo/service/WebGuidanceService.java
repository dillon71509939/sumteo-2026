package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.GuidanceMode;
import kr.ac.kopo.sumteo.constant.LocationSource;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.RecipientType;
import kr.ac.kopo.sumteo.constant.RequestSource;
import kr.ac.kopo.sumteo.constant.ResultCode;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.domain.GuidanceCase;
import kr.ac.kopo.sumteo.domain.NotificationDelivery;
import kr.ac.kopo.sumteo.domain.RecommendationRun;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import kr.ac.kopo.sumteo.dto.recommendation.CandidateResponseDto;
import kr.ac.kopo.sumteo.dto.web.FindWebMapResponseDto;
import kr.ac.kopo.sumteo.dto.web.UpdateWebLocationRequestDto;
import kr.ac.kopo.sumteo.dto.web.UpdateWebLocationResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.GuidanceException;
import kr.ac.kopo.sumteo.jwt.WebLinkTokenUtil;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.NotificationDeliveryRepository;
import kr.ac.kopo.sumteo.repository.RecommendationRunRepository;
import kr.ac.kopo.sumteo.util.GeoUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * F11 부모님 문자 링크 (API 명세서 40~42번).
 * 부모님은 계정이 없다. 주소 /w/{token} 의 토큰으로 안내 건을 찾는다 (DB 에는 토큰의 해시만 있다).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WebGuidanceService {

    private final GuidanceCaseRepository guidanceCaseRepository;
    private final RecommendationRunRepository recommendationRunRepository;
    private final NotificationDeliveryRepository notificationDeliveryRepository;
    private final RecommendationService recommendationService;
    private final NotificationService notificationService;

    /**
     * 40. 링크 열람. 처음 열면 열람 시각을 기록하고(SENT → OPENED), 아직 안 나간 2차 알림을 취소한다 (규칙 4).
     * 없는 토큰은 404, 한 번도 안 열고 유효 시간이 지난 링크는 410.
     */
    @Transactional
    public void open(String token) {
        GuidanceCase guidanceCase = guidanceCaseRepository.findByWebTokenHashForUpdate(WebLinkTokenUtil.hash(token))
                .orElseThrow(() -> new GuidanceException(ErrorCode.NOT_FOUND_GUIDANCE_CASE));
        LocalDateTime now = LocalDateTime.now();
        boolean neverOpened = guidanceCase.getOpenedAt() == null;
        if (neverOpened && guidanceCase.getExpiresAt() != null && guidanceCase.getExpiresAt().isBefore(now)) {
            throw new GuidanceException(ErrorCode.GUIDANCE_LINK_EXPIRED);
        }
        if (neverOpened && !guidanceCase.isClosed()) {
            guidanceCase.markOpened(now);
            notificationService.cancelWaiting(guidanceCase.getCaseId(), NotificationType.ESCALATION);
        }
    }

    /** 42. 화면에 그릴 것 전부: 특보 · 문자 본문 · 추천된 쉼터(가장 최근 추천) · 집 위치 */
    public FindWebMapResponseDto findMap(String token) {
        GuidanceCase guidanceCase = findByToken(token);
        RecommendationRun run = recommendationRunRepository.findFirstByCaseIdOrderByRunIdDesc(guidanceCase.getCaseId()).orElse(null);
        List<CandidateResponseDto> shelters = run == null ? List.of() : recommendationService.selectedCandidatesOf(run);
        String message = notificationDeliveryRepository
                .findFirstByGuidanceCase_CaseIdAndRecipientTypeAndNotificationTypeOrderByNotificationIdDesc(
                        guidanceCase.getCaseId(), RecipientType.ELDER, NotificationType.FIRST)
                .map(NotificationDelivery::getMessageSnapshot)
                .orElse(null);
        return new FindWebMapResponseDto(guidanceCase, run, shelters, message);
    }

    /** 41. 현재 위치로 다시 찾기 (F11 → F7): 등록 주소가 아니라 지금 서 있는 곳 기준으로 쉼터를 다시 고른다 */
    @Transactional
    public UpdateWebLocationResponseDto updateLocation(String token, UpdateWebLocationRequestDto request) {
        if (!GeoUtil.inKorea(request.lat(), request.lng())) {
            throw new GuidanceException(ErrorCode.INVALID_COORDINATE);
        }
        GuidanceCase guidanceCase = findByToken(token);
        if (guidanceCase.isClosed()) {
            throw new GuidanceException(ErrorCode.GUIDANCE_CLOSED);
        }
        if (guidanceCase.getMode() != GuidanceMode.SHELTER) {
            return new UpdateWebLocationResponseDto(ResultCode.NONE, List.of());   // 미세먼지: 쉼터 안내가 없다
        }
        RiskEvent riskEvent = guidanceCase.getRiskEvent();
        Integer accuracyM = request.accuracyM() == null ? null : (int) Math.round(request.accuracyM());
        RecommendationService.Result result = recommendationService.run(
                guidanceCase.getElder().getElderId(), guidanceCase.getCaseId(), guidanceCase.getElder().getRegion().getRegionId(),
                RequestSource.WEB, LocationSource.WEB, request.lat(), request.lng(), accuracyM,
                guidanceCase.getRiskRevision(), riskEvent.getRiskType(), riskEvent.getSeverityCode() == SeverityCode.WARNING);
        return new UpdateWebLocationResponseDto(result.run().getResultCode(), recommendationService.selectedCandidatesOf(result.run()));
    }

    private GuidanceCase findByToken(String token) {
        return guidanceCaseRepository.findByWebTokenHash(WebLinkTokenUtil.hash(token))
                .orElseThrow(() -> new GuidanceException(ErrorCode.NOT_FOUND_GUIDANCE_CASE));
    }
}
