package kr.ac.kopo.sumteo.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.kopo.sumteo.service.RegionService;
import kr.ac.kopo.sumteo.util.ResponseUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "지역 (Region)", description = "인천 기준 지역 — API 명세서 14")
@RestController
@RequiredArgsConstructor
@RequestMapping("/regions")
public class RegionController {

    private final RegionService regionService;

    @Operation(summary = "지역 목록", description = "인천광역시 1 + 군·구 11. parentRegionId 가 null 이면 인천광역시입니다.")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "data: [ { regionId, parentRegionId, regionCode, regionName, … } ]")})
    @GetMapping
    public ResponseEntity<?> findAllRegion() {
        return ResponseUtil.SUCCESS(regionService.findAllRegion());
    }
}
