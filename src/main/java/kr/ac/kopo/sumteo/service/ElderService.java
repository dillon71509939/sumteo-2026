package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.CloseReason;
import kr.ac.kopo.sumteo.constant.LinkStatus;
import kr.ac.kopo.sumteo.domain.CareLink;
import kr.ac.kopo.sumteo.domain.ElderProfile;
import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.dto.elder.CreateElderRequestDto;
import kr.ac.kopo.sumteo.dto.elder.CreateElderResponseDto;
import kr.ac.kopo.sumteo.dto.elder.FindOneElderResponseDto;
import kr.ac.kopo.sumteo.dto.elder.RecentCaseResponseDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderConsentRequestDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderConsentResponseDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderRequestDto;
import kr.ac.kopo.sumteo.dto.elder.UpdateElderResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.ElderException;
import kr.ac.kopo.sumteo.jwt.JwtPrincipal;
import kr.ac.kopo.sumteo.repository.AppUserRepository;
import kr.ac.kopo.sumteo.repository.CareLinkRepository;
import kr.ac.kopo.sumteo.repository.ElderProfileRepository;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import kr.ac.kopo.sumteo.util.GeoUtil;
import kr.ac.kopo.sumteo.util.TextUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** 부모님 등록·조회·수정·동의 (API 명세서 7~10번) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ElderService {

    private final ElderProfileRepository elderProfileRepository;
    private final RegionRepository regionRepository;
    private final CareLinkRepository careLinkRepository;
    private final AppUserRepository appUserRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;
    private final CareLinkService careLinkService;
    private final GuidanceCaseService guidanceCaseService;

    /** 부모님 등록. 등록한 보호자는 바로 활성 연결이 된다 (규칙 8) */
    @Transactional
    public CreateElderResponseDto save(Long guardianId, CreateElderRequestDto request) {
        Region region = findDistrict(request.regionId());
        checkCoordinate(request.lat(), request.lng());
        boolean consent = Boolean.TRUE.equals(request.consentSms());

        ElderProfile elder = ElderProfile.builder()
                .region(region)
                .displayName(request.displayName())
                .phone(TextUtil.normalizePhone(request.phone()))   // 어떻게 치든 010-0000-0000 모양으로 저장
                .registeredLat(GeoUtil.toDecimal(request.lat()))
                .registeredLng(GeoUtil.toDecimal(request.lng()))
                .consentSms(consent)
                .consentedAt(consent ? LocalDateTime.now() : null)
                .regionRevision(1)
                .build();
        elderProfileRepository.save(elder);

        CareLink link = CareLink.builder()
                .guardian(appUserRepository.getReferenceById(guardianId))
                .elder(elder)
                .relationshipLabel(request.relationshipLabel())
                .status(LinkStatus.ACTIVE)
                .build();
        careLinkRepository.save(link);
        return new CreateElderResponseDto(elder.getElderId(), link.getCareLinkId());
    }

    public FindOneElderResponseDto findOne(JwtPrincipal loginUser, Long elderId) {
        careLinkService.checkAccess(loginUser, elderId);
        ElderProfile elder = findElder(elderId);
        long guardianCount = careLinkRepository.countByElder_ElderIdAndStatus(elderId, LinkStatus.ACTIVE);
        List<RecentCaseResponseDto> recentCases = guidanceCaseRepository.findTop5ByElder_ElderIdOrderByCaseIdDesc(elderId).stream()
                .map(RecentCaseResponseDto::new)
                .toList();
        return new FindOneElderResponseDto(elder, guardianCount, recentCases);
    }

    /** 수정. 사시는 지역이 바뀌면 지역 버전을 올리고, 진행 중이던 안내를 REGION_CHANGED 로 닫는다 (규칙 6) */
    @Transactional
    public UpdateElderResponseDto updateElder(JwtPrincipal loginUser, Long elderId, UpdateElderRequestDto request) {
        careLinkService.checkAccess(loginUser, elderId);
        ElderProfile elder = findElder(elderId);
        checkCoordinate(request.lat(), request.lng());

        elder.updateProfile(request.displayName(), TextUtil.normalizePhone(request.phone()),
                GeoUtil.toDecimal(request.lat()), GeoUtil.toDecimal(request.lng()));

        boolean regionChanged = !elder.getRegion().getRegionId().equals(request.regionId());
        if (regionChanged) {
            elder.changeRegion(findDistrict(request.regionId()));
            guidanceCaseService.closeOpenCasesOfElder(elderId, CloseReason.REGION_CHANGED);
        }
        return new UpdateElderResponseDto(elderId, regionChanged);
    }

    /** 문자 수신 동의 등록·철회. 철회하면 진행 중이던 안내를 CONSENT_REVOKED 로 닫는다 (규칙 6) */
    @Transactional
    public UpdateElderConsentResponseDto updateConsent(JwtPrincipal loginUser, Long elderId, UpdateElderConsentRequestDto request) {
        careLinkService.checkAccess(loginUser, elderId);
        ElderProfile elder = findElder(elderId);
        elder.changeConsent(request.consentSms(), LocalDateTime.now());
        if (!request.consentSms()) {
            guidanceCaseService.closeOpenCasesOfElder(elderId, CloseReason.CONSENT_REVOKED);
        }
        return new UpdateElderConsentResponseDto(elderId, request.consentSms());
    }

    private ElderProfile findElder(Long elderId) {
        return elderProfileRepository.findById(elderId)
                .orElseThrow(() -> new ElderException(ErrorCode.NOT_FOUND_ELDER));
    }

    /** 부모님이 사시는 곳은 인천의 군·구여야 한다 (인천광역시 자체는 안 됨) */
    private Region findDistrict(Long regionId) {
        Region region = regionRepository.findById(regionId).orElse(null);
        if (region == null || region.getParent() == null) {
            throw new ElderException(ErrorCode.INVALID_REGION);
        }
        return region;
    }

    private void checkCoordinate(Double lat, Double lng) {
        if (!GeoUtil.validPair(lat, lng)) {
            throw new ElderException(ErrorCode.INVALID_COORDINATE);
        }
    }
}
