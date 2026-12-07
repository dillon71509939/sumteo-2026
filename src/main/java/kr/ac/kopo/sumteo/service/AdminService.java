package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.dto.admin.DeleteUserResponseDto;
import kr.ac.kopo.sumteo.repository.RecommendationRunRepository;
import kr.ac.kopo.sumteo.repository.CandidateEvaluationRepository;
import kr.ac.kopo.sumteo.repository.NotificationAttemptRepository;
import kr.ac.kopo.sumteo.repository.ElderProfileRepository;
import kr.ac.kopo.sumteo.client.LlmClient;
import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.constant.CaseStatus;
import kr.ac.kopo.sumteo.constant.DeliveryStatus;
import kr.ac.kopo.sumteo.constant.EligibilityCode;
import kr.ac.kopo.sumteo.constant.HoursStatus;
import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.constant.LlmUseCase;
import kr.ac.kopo.sumteo.constant.NotificationType;
import kr.ac.kopo.sumteo.constant.RiskStatus;
import kr.ac.kopo.sumteo.constant.Role;
import kr.ac.kopo.sumteo.constant.ShelterType;
import kr.ac.kopo.sumteo.domain.AppUser;
import kr.ac.kopo.sumteo.domain.LlmExecution;
import kr.ac.kopo.sumteo.dto.admin.CaseStatResponseDto;
import kr.ac.kopo.sumteo.dto.admin.FindOneUserDetailResponseDto;
import kr.ac.kopo.sumteo.dto.admin.FindAllUserResponseDto;
import kr.ac.kopo.sumteo.dto.admin.UpdateUserProfileRequestDto;
import kr.ac.kopo.sumteo.dto.user.FindOneUsersResponseDto;
import kr.ac.kopo.sumteo.dto.admin.DeliveryStatResponseDto;
import kr.ac.kopo.sumteo.dto.admin.FindAllLlmExecutionResponseDto;
import kr.ac.kopo.sumteo.dto.admin.FindDashboardResponseDto;
import kr.ac.kopo.sumteo.dto.admin.FindHealthResponseDto;
import kr.ac.kopo.sumteo.dto.admin.InactiveLinkResponseDto;
import kr.ac.kopo.sumteo.dto.admin.ReviewLlmExecutionRequestDto;
import kr.ac.kopo.sumteo.dto.admin.ReviewLlmExecutionResponseDto;
import kr.ac.kopo.sumteo.dto.admin.RiskStatResponseDto;
import kr.ac.kopo.sumteo.dto.admin.ShelterStatResponseDto;
import kr.ac.kopo.sumteo.dto.guidance.FindAllGuidanceCaseResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.LlmException;
import kr.ac.kopo.sumteo.error.exception.UserException;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import kr.ac.kopo.sumteo.repository.CareLinkRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.LlmExecutionRepository;
import kr.ac.kopo.sumteo.repository.NotificationDeliveryRepository;
import kr.ac.kopo.sumteo.repository.RiskEventRepository;
import kr.ac.kopo.sumteo.repository.ShelterRepository;
import kr.ac.kopo.sumteo.repository.SourceRecordRepository;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/** 관리자 콘솔: 요약 지표(F13) · LLM 기록 검토(#16) (API 명세서 44~46번) · 사용자 목록 · 수정 · 삭제 (제출 뒤 추가) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminService {

    private final SourceRecordRepository sourceRecordRepository;
    private final ShelterRepository shelterRepository;
    private final RiskEventRepository riskEventRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;
    private final NotificationDeliveryRepository notificationDeliveryRepository;
    private final LlmExecutionRepository llmExecutionRepository;
    private final CareLinkRepository careLinkRepository;
    private final AppUserRepository appUserRepository;
    private final ElderProfileRepository elderProfileRepository;
    private final NotificationAttemptRepository notificationAttemptRepository;
    private final CandidateEvaluationRepository candidateEvaluationRepository;
    private final RecommendationRunRepository recommendationRunRepository;
    private final LlmClient llmClient;
    private final PublicDataClient publicDataClient;

    @Value("${sumteo.demo.mode}")
    private boolean demoMode;
    @Value("${sumteo.guidance.escalate-minutes}")
    private int escalateMinutes;

    public FindAllUserResponseDto findUsers(String query, Role role, int page) {
        final int pageSize = 20;
        String term = query.strip();
        if (page < 0 || page > Integer.MAX_VALUE / pageSize || term.length() > 50) {
            throw new UserException(ErrorCode.INVALID_REQUEST);
        }
        // 숫자와 - 만 3자리 이상 적었으면 전화번호로도 찾는다 ("01" 이 든 아이디를 찾다가 번호까지 걸리지 않게)
        String phone = term.matches("[0-9-]+") ? term.replace("-", "") : "";
        var users = appUserRepository.searchAccounts(role, term, phone.length() >= 3 ? phone : "", PageRequest.of(page, pageSize));
        return new FindAllUserResponseDto(users.map(FindAllUserResponseDto.Row::new).getContent(),
                users.getTotalElements(), page, users.getTotalPages());
    }

    public FindOneUserDetailResponseDto findUserDetail(Long userId, Long currentUserId) {
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
        var links = careLinkRepository.findAllByGuardian(userId).stream()
                .map(link -> new FindOneUserDetailResponseDto.FamilyLink(link, careLinkRepository.countOtherGuardians(link.getElder().getElderId(), userId)))
                .toList();
        return new FindOneUserDetailResponseDto(new FindOneUsersResponseDto(user), links, userId.equals(currentUserId));
    }

    @Transactional
    public FindOneUsersResponseDto updateUserProfile(Long userId, UpdateUserProfileRequestDto request) {
        AppUser user = appUserRepository.findForProfileUpdate(userId)
                .orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
        String name = request.displayName().strip();
        // 전화번호는 가입 때처럼 010-0000-0000 모양으로 맞춰 저장한다. 보호자는 알림을 받아야 하므로 비울 수 없다
        String phone = request.phone() == null || request.phone().isBlank() ? null : TextUtil.normalizePhone(request.phone());
        if (phone == null && user.getRole() == Role.GUARDIAN) {
            throw new UserException(ErrorCode.INVALID_REQUEST, "phone: 보호자 계정은 휴대전화 번호를 비울 수 없습니다.");
        }
        if (!name.equals(user.getDisplayName()) || !Objects.equals(phone, user.getPhone())) {
            if (!Objects.equals(request.previousDisplayName(), user.getDisplayName())
                    || !Objects.equals(request.previousPhone(), user.getPhone())) {
                throw new UserException(ErrorCode.USER_PROFILE_CHANGED);
            }
            // 한 전화번호로는 계정 하나만 (가입 때와 같은 규칙). 번호를 바꿀 때만 본다
            boolean phoneChanged = phone != null && !samePhone(phone, user.getPhone());
            if (phoneChanged && appUserRepository.existsByPhoneIn(List.of(phone, phone.replace("-", "")))) {
                throw new UserException(ErrorCode.DUPLICATED_PHONE);
            }
            user.updateProfile(name, phone);
        }
        return new FindOneUsersResponseDto(user);
    }

    /**
     * 계정 삭제 (관리자). 되돌릴 수 없다 — 화면이 한 번 더 묻는다.
     * 보호자 계정만 지울 수 있다. 관리자 계정과 지금 로그인한 내 계정은 409 CANNOT_DELETE_USER.
     *
     * DB 의 외래 키에 "함께 지우기"(ON DELETE CASCADE)가 없어서, 딸린 기록을 아래 순서(잎 → 뿌리)로 직접 지운다.
     *   ① 이 보호자만 모시던 부모님: 발송 시도 → 발송 → LLM 기록(안내문) → 후보 판정 → 추천 → 안내 건 → 연결 → 부모님
     *   ② 다른 보호자가 있는 부모님: 부모님과 그 기록은 남기고, 이 보호자에게 간 알림(시도 → 발송)과 연결만
     *   ③ 계정
     * 쉼터 · 원문 · 특보 같은 공용 자료는 건드리지 않는다.
     */
    @Transactional
    public DeleteUserResponseDto deleteUser(Long userId, Long currentUserId) {
        AppUser user = appUserRepository.findById(userId).orElseThrow(() -> new UserException(ErrorCode.NOT_FOUND_USER));
        if (user.getRole() != Role.GUARDIAN || userId.equals(currentUserId)) {
            throw new UserException(ErrorCode.CANNOT_DELETE_USER);
        }
        List<Long> linkedElders = careLinkRepository.findAllByGuardian(userId).stream().map(link -> link.getElder().getElderId()).distinct().toList();
        List<Long> onlyMine = linkedElders.stream().filter(elderId -> careLinkRepository.countOtherGuardians(elderId, userId) == 0).toList();

        if (!onlyMine.isEmpty()) {                                    // ①
            notificationAttemptRepository.deleteByElderIds(onlyMine);
            notificationDeliveryRepository.deleteByElderIds(onlyMine);
            llmExecutionRepository.deleteByElderIds(onlyMine);
            candidateEvaluationRepository.deleteByElderIds(onlyMine);
            recommendationRunRepository.deleteByElderIds(onlyMine);
            guidanceCaseRepository.deleteByElderIds(onlyMine);
        }
        notificationAttemptRepository.deleteByGuardian(userId);       // ②
        notificationDeliveryRepository.deleteByGuardian(userId);
        careLinkRepository.deleteByGuardian(userId);
        if (!onlyMine.isEmpty()) {
            elderProfileRepository.deleteAllByIdInBatch(onlyMine);
        }
        appUserRepository.deleteById(userId);                         // ③
        return new DeleteUserResponseDto(userId, onlyMine.size(), linkedElders.size() - onlyMine.size());
    }

    /** 하이픈이 있든 없든 같은 번호인가 */
    private static boolean samePhone(String a, String b) {
        return a != null && b != null && a.replaceAll("\\D", "").equals(b.replaceAll("\\D", ""));
    }

    /** 44. 대시보드: 정상·제외 건수, 발송 성공률, 열람률, 2차 알림 건수 (기획안 F13) */
    public FindDashboardResponseDto findDashboard() {
        ShelterStatResponseDto shelters = new ShelterStatResponseDto(
                shelterRepository.countByActiveTrue(),
                shelterRepository.countByActiveTrueAndShelterType(ShelterType.HEAT),
                shelterRepository.countByActiveTrueAndShelterType(ShelterType.COLD),
                shelterRepository.countByActiveTrueAndEligibilityCode(EligibilityCode.OPEN),
                shelterRepository.countByActiveTrueAndEligibilityCode(EligibilityCode.MEMBER_ONLY),
                shelterRepository.countByActiveTrueAndHoursStatusNot(HoursStatus.UNKNOWN));

        RiskStatResponseDto risk = new RiskStatResponseDto(
                riskEventRepository.countByStatus(RiskStatus.ACTIVE), riskEventRepository.count());

        long sentAny = guidanceCaseRepository.countBySentAtIsNotNull();
        long openedAny = guidanceCaseRepository.countByOpenedAtIsNotNull();
        CaseStatResponseDto cases = new CaseStatResponseDto(
                guidanceCaseRepository.count(),
                guidanceCaseRepository.countByCaseStatus(CaseStatus.SENT),
                guidanceCaseRepository.countByCaseStatus(CaseStatus.OPENED),
                guidanceCaseRepository.countByCaseStatus(CaseStatus.ESCALATED),
                guidanceCaseRepository.countByCaseStatus(CaseStatus.CLOSED),
                openedAny, sentAny, percent(openedAny, sentAny));

        long sent = notificationDeliveryRepository.countByStatus(DeliveryStatus.SENT);
        long failed = notificationDeliveryRepository.countByStatus(DeliveryStatus.FAILED);
        long unknown = notificationDeliveryRepository.countByStatus(DeliveryStatus.UNKNOWN);
        DeliveryStatResponseDto deliveries = new DeliveryStatResponseDto(
                notificationDeliveryRepository.count(), sent, failed, unknown,
                notificationDeliveryRepository.countByStatus(DeliveryStatus.CANCELLED),
                notificationDeliveryRepository.countByStatus(DeliveryStatus.PENDING) + notificationDeliveryRepository.countByStatus(DeliveryStatus.SENDING),
                notificationDeliveryRepository.countByNotificationType(NotificationType.ESCALATION),
                percent(sent, sent + failed + unknown));

        List<InactiveLinkResponseDto> inactiveLinks = careLinkRepository.findTop30ByStatusOrderByCareLinkIdDesc(LinkStatus.RELEASED).stream()
                .map(link -> new InactiveLinkResponseDto(link, notificationDeliveryRepository.existsByCareLink_CareLinkId(link.getCareLinkId())))
                .toList();
        List<FindAllGuidanceCaseResponseDto> recentCases = guidanceCaseRepository.findAllGuidanceCase(null, PageRequest.of(0, 20)).stream()
                .map(FindAllGuidanceCaseResponseDto::new)
                .toList();

        return new FindDashboardResponseDto(sourceRecordRepository.countByValidationStatus(), sourceRecordRepository.countByRejectReason(), shelters, risk, cases, deliveries,
                llmExecutionRepository.findStatByUseCase(), inactiveLinks, recentCases);
    }

    /** part / whole 을 소수 한 자리 퍼센트로. whole 이 0 이면 null (나눌 수 없음) */
    private static Double percent(long part, long whole) {
        return whole == 0 ? null : Math.round(1000.0 * part / whole) / 10.0;
    }

    /** 45. LLM 실행 기록 (최근 200건) */
    public List<FindAllLlmExecutionResponseDto> findAllLlmExecution(LlmUseCase useCase, boolean failedOnly) {
        return llmExecutionRepository.findAllLlmExecution(useCase, failedOnly, PageRequest.of(0, 200)).stream()
                .map(execution -> new FindAllLlmExecutionResponseDto(execution, reviewerName(execution.getReviewedBy())))
                .toList();
    }

    private String reviewerName(Long reviewerId) {
        return reviewerId == null ? null : appUserRepository.findById(reviewerId).map(AppUser::getDisplayName).orElse(null);
    }

    /** 46. LLM 결과 검토: 누가 봤는지 남긴다. 거부하면 "대체 적용"으로 표시 */
    @Transactional
    public ReviewLlmExecutionResponseDto reviewLlmExecution(Long reviewerId, Long llmExecutionId, ReviewLlmExecutionRequestDto request) {
        LlmExecution execution = llmExecutionRepository.findById(llmExecutionId)
                .orElseThrow(() -> new LlmException(ErrorCode.NOT_FOUND_LLM_EXECUTION));
        boolean approve = request == null || request.approve() == null || request.approve();
        execution.review(reviewerId, approve);
        return new ReviewLlmExecutionResponseDto(llmExecutionId, approve, reviewerId);
    }

    /** 서버 상태 (화면 위쪽의 "시연 모드 · LLM · 공공 API" 표시) */
    public FindHealthResponseDto findHealth() {
        return new FindHealthResponseDto(true, demoMode, llmClient.enabled(), publicDataClient.enabled(),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), escalateMinutes);
    }
}
