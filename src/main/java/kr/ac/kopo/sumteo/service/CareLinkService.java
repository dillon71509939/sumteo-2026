package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import kr.ac.kopo.sumteo.dto.carelink.CareLinkStatusResponseDto;
import kr.ac.kopo.sumteo.dto.carelink.CreateCareLinkRequestDto;
import kr.ac.kopo.sumteo.dto.carelink.FindAllCareLinkResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.CareLinkException;
import kr.ac.kopo.sumteo.error.exception.ElderException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import kr.ac.kopo.sumteo.repository.CareLinkRepository;
import kr.ac.kopo.sumteo.repository.ElderProfileRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 보호자 ↔ 부모님 연결 (API 명세서 11~13 · 47번, 규칙 8).
 * 최초 등록자는 바로 ACTIVE, 추가 보호자는 관리자가 승인해야 ACTIVE 가 된다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CareLinkService {

    private static final String WAITING_ADMIN = "WAITING_ADMIN";

    private final CareLinkRepository careLinkRepository;
    private final ElderProfileRepository elderProfileRepository;
    private final AppUserRepository appUserRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;
    private final NotificationService notificationService;

    /**
     * "이 사람이 이 부모님의 정보를 봐도 되나". 관리자는 항상 가능, 보호자는 활성 연결이 있어야 한다.
     * 주소 규칙(SecurityConfig)으로는 알 수 없어서 여러 Service 가 이 메서드를 부른다.
     */
    public void checkAccess(JwtPrincipal loginUser, Long elderId) {
        if (loginUser.isAdmin()) {
            return;
        }
        if (!careLinkRepository.existsByGuardian_UserIdAndElder_ElderIdAndStatus(loginUser.getUserId(), elderId, LinkStatus.ACTIVE)) {
            throw new ElderException(ErrorCode.FORBIDDEN_ACCESS);
        }
    }

    public List<FindAllCareLinkResponseDto> findAllCareLink(Long guardianId) {
        return careLinkRepository.findAllByGuardian(guardianId).stream()
                .map(link -> new FindAllCareLinkResponseDto(link, lastCaseStatus(link.getElder().getElderId())))
                .toList();
    }

    private String lastCaseStatus(Long elderId) {
        return guidanceCaseRepository.findFirstByElder_ElderIdOrderByCaseIdDesc(elderId)
                .map(guidanceCase -> guidanceCase.getCaseStatus().name())
                .orElse(null);
    }

    /** 추가 보호자 연결 요청: 부모님을 전화번호로 찾고, 관리자 확인 전까지 RELEASED(비활성) 행으로 둔다 */
    @Transactional
    public CareLinkStatusResponseDto save(Long guardianId, CreateCareLinkRequestDto request) {
        // 저장할 때와 같은 모양(010-0000-0000)으로 맞춰서 찾는다 — 붙여 쓰든 띄어 쓰든 같은 부모님을 찾는다
        List<ElderProfile> found = elderProfileRepository.findByPhone(TextUtil.normalizePhone(request.elderPhone()));
        if (found.isEmpty()) {
            throw new ElderException(ErrorCode.NOT_FOUND_ELDER);
        }
        if (found.size() > 1) {
            throw new CareLinkException(ErrorCode.DUPLICATED_ELDER_PHONE);
        }
        ElderProfile elder = found.get(0);
        CareLink existing = careLinkRepository.findByGuardian_UserIdAndElder_ElderId(guardianId, elder.getElderId()).orElse(null);
        if (existing != null) {
            if (existing.isActive()) {
                throw new CareLinkException(ErrorCode.ALREADY_LINKED);
            }
            return new CareLinkStatusResponseDto(existing.getCareLinkId(), WAITING_ADMIN);   // 다시 요청: 기존 행을 그대로 쓴다
        }
        AppUser guardian = appUserRepository.getReferenceById(guardianId);   // 번호만 아는 상태로 FK 를 건다 (SELECT 없음)
        CareLink link = CareLink.builder()
                .guardian(guardian)
                .elder(elder)
                .relationshipLabel(request.relationshipLabel())
                .status(LinkStatus.RELEASED)
                .build();
        careLinkRepository.save(link);
        return new CareLinkStatusResponseDto(link.getCareLinkId(), WAITING_ADMIN);
    }

    /** 연결 해제: 안내는 그대로 두고 그 보호자 몫의 대기 중 알림만 취소한다 (규칙 6) */
    @Transactional
    public CareLinkStatusResponseDto releaseCareLink(JwtPrincipal loginUser, Long careLinkId) {
        CareLink link = findCareLink(careLinkId);
        if (!loginUser.isAdmin() && !link.getGuardian().getUserId().equals(loginUser.getUserId())) {
            throw new CareLinkException(ErrorCode.PERMISSION_DENIED);
        }
        link.release();
        notificationService.cancelWaitingOfCareLink(careLinkId);
        return new CareLinkStatusResponseDto(careLinkId, LinkStatus.RELEASED.name());
    }

    /** 관리자 승인 → ACTIVE */
    @Transactional
    public CareLinkStatusResponseDto approveCareLink(Long careLinkId) {
        CareLink link = findCareLink(careLinkId);
        link.activate();
        return new CareLinkStatusResponseDto(careLinkId, LinkStatus.ACTIVE.name());
    }

    private CareLink findCareLink(Long careLinkId) {
        return careLinkRepository.findById(careLinkId)
                .orElseThrow(() -> new CareLinkException(ErrorCode.NOT_FOUND_CARE_LINK));
    }
}
