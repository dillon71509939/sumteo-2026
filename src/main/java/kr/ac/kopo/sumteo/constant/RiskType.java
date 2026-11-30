package kr.ac.kopo.sumteo.constant;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;

/** 위험 종류. 종류마다 한글 이름, 단계 순서(낮음 → 높음), 행동요령 한 문장을 같이 둔다 */
@Getter
@RequiredArgsConstructor
public enum RiskType {
    HEAT("폭염", List.of(SeverityCode.ADVISORY, SeverityCode.WARNING), "물을 자주 드시고 한낮 외출은 피하세요."),
    COLD("한파", List.of(SeverityCode.ADVISORY, SeverityCode.WARNING), "따뜻하게 입고 빙판길을 조심하세요."),
    PM("미세먼지", List.of(SeverityCode.BAD, SeverityCode.VERY_BAD), "외출을 줄이고 나갈 땐 마스크를 쓰세요.");

    private final String ko;
    /** 이 종류에서 쓸 수 있는 단계. 뒤에 있을수록 높은 단계 (격상 판정에 쓴다) */
    private final List<SeverityCode> levels;
    /** 행동요령 기본 문장 (기상청·에어코리아 행동요령을 줄인 것) */
    private final String advice;

    /** 쉼터 안내가 있는 종류인가. 미세먼지는 쉼터 없이 주의 안내만 한다 */
    public boolean hasShelter() {
        return this != PM;
    }
}
