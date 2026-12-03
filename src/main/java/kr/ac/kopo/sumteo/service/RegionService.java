package kr.ac.kopo.sumteo.service;

import kr.ac.kopo.sumteo.dto.region.FindAllRegionResponseDto;
import kr.ac.kopo.sumteo.repository.RegionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 기준 지역 조회 (API 명세서 14번) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegionService {

    private final RegionRepository regionRepository;

    public List<FindAllRegionResponseDto> findAllRegion() {
        return regionRepository.findAllRegion();
    }
}
