package kr.ac.kopo.sumteo.constant;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 위험 단계. 폭염·한파는 주의보 < 경보, 미세먼지는 나쁨 < 매우 나쁨 */
@Getter
@RequiredArgsConstructor
public enum SeverityCode {
    ADVISORY("주의보"), WARNING("경보"), BAD("나쁨"), VERY_BAD("매우 나쁨");

    private final String ko;
}
