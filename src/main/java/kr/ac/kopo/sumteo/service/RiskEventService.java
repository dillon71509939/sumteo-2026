package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.constant.RiskAction;
import kr.ac.kopo.sumteo.constant.RiskStatus;
import kr.ac.kopo.sumteo.constant.RiskType;
import kr.ac.kopo.sumteo.constant.SeverityCode;
import kr.ac.kopo.sumteo.constant.ValidationStatus;
import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.domain.RiskEvent;
import kr.ac.kopo.sumteo.domain.SourceRecord;
import kr.ac.kopo.sumteo.dto.risk.FindAllRiskEventResponseDto;
import kr.ac.kopo.sumteo.dto.risk.IngestRiskEventResponseDto;
import kr.ac.kopo.sumteo.error.ErrorCode;
import kr.ac.kopo.sumteo.error.exception.RiskException;
import kr.ac.kopo.sumteo.repository.GuidanceCaseRepository;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import kr.ac.kopo.sumteo.repository.RiskEventRepository;
import kr.ac.kopo.sumteo.repository.SourceRecordRepository;
import kr.ac.kopo.sumteo.util.HashUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * F5 특보 수신 · 중복 · 격상 판정 (#10). 들어온 특보 1건을 아래 중 하나로 가른다.
 *
 *   그 지역 · 그 종류로 발효 중인 특보가 …
 *     없다                  → ISSUED     새 특보 등록
 *     있고, 더 높은 단계다   → UPGRADED   단계를 올리고 revision + 1
 *     있고, 같거나 낮다      → DUPLICATE  아무것도 하지 않음 ("같은 특보는 한 번만")
 *   해제가 왔다              → LIFTED     (발효 중인 게 없으면 NOT_ACTIVE)
 *
 * 여기서는 risk_event 표만 바꾼다. 그 결과에 따라 안내를 만들고 보내는 것은 GuidanceFlowService 가 이어서 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RiskEventService {

    private final RiskEventRepository riskEventRepository;
    private final RegionRepository regionRepository;
    private final SourceRecordRepository sourceRecordRepository;
    private final GuidanceCaseRepository guidanceCaseRepository;

    /**
     * @param severity       해제일 때는 없어도 된다
     * @param lifted         true 면 해제
     * @param sourceRecordId 공공 API 원문 번호. 관리자가 직접 넣은 특보면 null
     */
    @Transactional
    public IngestRiskEventResponseDto judge(Long regionId, RiskType riskType, SeverityCode severity, boolean lifted, Long sourceRecordId) {
        if (!lifted && (severity == null || !riskType.getLevels().contains(severity))) {
            throw new RiskException(ErrorCode.INVALID_SEVERITY, riskType + " 은 " + riskType.getLevels() + " 중 하나");
        }
        // 지역 행을 잠근다. 같은 지역의 특보가 동시에 두 번 들어오면 뒤의 것은 여기서 기다렸다가,
        // 앞의 것이 등록한 특보를 보고 DUPLICATE 가 된다 (잠그지 않으면 둘 다 "없다"고 보고 두 번 등록하려 한다)
        Region region = regionRepository.findByIdForUpdate(regionId)
                .orElseThrow(() -> new RiskException(ErrorCode.NOT_FOUND_REGION));
        RiskEvent active = riskEventRepository
                .findFirstByRegion_RegionIdAndRiskTypeAndStatusOrderByRiskEventIdDesc(regionId, riskType, RiskStatus.ACTIVE)
                .orElse(null);
        LocalDateTime now = LocalDateTime.now();

        // ── 해제 ──
        if (lifted) {
            if (active == null) {
                return new IngestRiskEventResponseDto(null, RiskAction.NOT_ACTIVE, null);
            }
            active.lift(now);
            return new IngestRiskEventResponseDto(active.getRiskEventId(), RiskAction.LIFTED, active.getRevision());
        }

        // ── 새 특보 ──
        if (active == null) {
            // event_key = 지역코드:종류:날짜. 같은 날 해제 후 다시 발효되면 새 특보이므로 #2, #3 … 을 붙인다 (UNIQUE 칸)
            String baseKey = region.getRegionCode() + ":" + riskType + ":" + now.toLocalDate();
            long sameDay = riskEventRepository.countByEventKeyOrEventKeyStartingWith(baseKey, baseKey + "#");
            RiskEvent riskEvent = RiskEvent.builder()
                    .region(region)
                    .currentSourceRecordId(sourceRecordId)
                    .eventKey(sameDay == 0 ? baseKey : baseKey + "#" + (sameDay + 1))
                    .riskType(riskType)
                    .severityCode(severity)
                    .revision(1)
                    .status(RiskStatus.ACTIVE)
                    .startedAt(now)
                    .build();
            riskEventRepository.save(riskEvent);
            return new IngestRiskEventResponseDto(riskEvent.getRiskEventId(), RiskAction.ISSUED, 1);
        }

        // ── 이미 발효 중: 격상인가 중복인가 (levels 목록에서 뒤에 있을수록 높은 단계) ──
        boolean higher = riskType.getLevels().indexOf(severity) > riskType.getLevels().indexOf(active.getSeverityCode());
        if (!higher) {
            return new IngestRiskEventResponseDto(active.getRiskEventId(), RiskAction.DUPLICATE, active.getRevision());
        }
        active.upgrade(severity, sourceRecordId);
        return new IngestRiskEventResponseDto(active.getRiskEventId(), RiskAction.UPGRADED, active.getRevision());
    }

    /**
     * 그 지역 · 그 종류로 발효 중인 특보가 "공공 API 조회로 들어온 것"인가 (원문 번호가 있는가).
     * 조회에서 특보가 사라졌을 때 자동으로 해제해도 되는지 가릴 때 쓴다 — 관리자가 직접 넣은 특보는 자동으로 해제하지 않는다.
     */
    public boolean isActiveFromPoll(Long regionId, RiskType riskType) {
        return riskEventRepository
                .findFirstByRegion_RegionIdAndRiskTypeAndStatusOrderByRiskEventIdDesc(regionId, riskType, RiskStatus.ACTIVE)
                .map(riskEvent -> riskEvent.getCurrentSourceRecordId() != null)
                .orElse(false);
    }

    /** 공공 API 응답 원문을 source_record 에 남긴다 (F1). 같은 내용을 이미 받았으면 그 행을 다시 쓴다 */
    @Transactional
    public Long storeRaw(String sourceName, String datasetCode, String sourceKey, String payload) {
        String hash = HashUtil.sha256(payload);
        return sourceRecordRepository.findBySourceNameAndDatasetCodeAndSourceKeyAndRecordHash(sourceName, datasetCode, sourceKey, hash)
                .map(SourceRecord::getSourceRecordId)
                .orElseGet(() -> sourceRecordRepository.save(SourceRecord.builder()
                        .batchId("POLL" + System.currentTimeMillis())
                        .sourceName(sourceName)
                        .datasetCode(datasetCode)
                        .sourceKey(sourceKey)
                        .recordHash(hash)
                        .rawPayload(payload)
                        .fetchedAt(LocalDateTime.now())
                        .validationStatus(ValidationStatus.OK)
                        .build()).getSourceRecordId());
    }

    /** API 27. 발효 중인 특보 (all = true 면 해제된 것까지 최근 50건) */
    public List<FindAllRiskEventResponseDto> findAllRiskEvent(boolean all) {
        return riskEventRepository.findAllRiskEvent(all ? null : RiskStatus.ACTIVE, PageRequest.of(0, 50)).stream()
                .map(riskEvent -> new FindAllRiskEventResponseDto(riskEvent,
                        guidanceCaseRepository.countByRiskEvent_RiskEventId(riskEvent.getRiskEventId())))
                .toList();
    }
}
