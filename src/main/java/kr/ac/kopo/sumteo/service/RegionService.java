package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.domain.Region;
import kr.ac.kopo.sumteo.dto.region.FindAllRegionResponseDto;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** 기준 지역 조회 (API 명세서 14번) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegionService {

    private final RegionRepository regionRepository;

    public List<FindAllRegionResponseDto> findAllRegion() {
        return regionRepository.findAllRegion();
    }

    /** 2026년 7월 개편으로 새로 정해진 시군구 코드 (이슈 #4. 국가법령정보센터 시군구 코드표) */
    private static final Map<String, String> NEW_CODES = Map.of("제물포구", "28125", "영종구", "28155", "서해구", "28275", "검단구", "28290");

    /**
     * 이미 돌고 있는 DB 의 시군구 코드를 개편 뒤 값으로 맞춘다. 시드 파일은 고쳤지만 시드는 DB 를 처음 만들 때만 돌기 때문에,
     * 서버가 켜질 때 한 번 확인한다. 이미 맞으면 아무것도 하지 않는다.
     * @return 고친 지역 수
     */
    @Transactional
    public int alignRegionCodes() {
        int changed = 0;
        for (Region region : regionRepository.findByParentIsNotNull()) {
            String code = NEW_CODES.get(region.getRegionName());
            if (code != null && !code.equals(region.getRegionCode())) {
                region.changeRegionCode(code);
                changed++;
            }
        }
        return changed;
    }
}
