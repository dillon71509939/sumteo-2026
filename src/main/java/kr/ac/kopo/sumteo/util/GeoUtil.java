package kr.ac.kopo.sumteo.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 좌표 계산 도구: 두 점 사이 거리, 국내 범위 확인, 저장용 반올림 */
public final class GeoUtil {

    private static final double EARTH_RADIUS_M = 6_371_000;

    private GeoUtil() {
    }

    /** 하버사인 공식: 위도·경도로 주어진 두 점 사이의 직선거리(m) */
    public static int distanceM(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return (int) Math.round(2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
    }

    /** 국내 범위(위도 33~39, 경도 124~132)인가 — DDL 의 CHECK 제약과 같은 범위 */
    public static boolean inKorea(Double lat, Double lng) {
        return lat != null && lng != null && lat >= 33 && lat <= 39 && lng >= 124 && lng <= 132;
    }

    /** 좌표 한 쌍이 올바른가: 둘 다 없거나, 둘 다 있고 국내 범위 */
    public static boolean validPair(Double lat, Double lng) {
        if (lat == null && lng == null) {
            return true;
        }
        return inKorea(lat, lng);
    }

    /** 규칙 9: 조회 좌표는 소수 3자리(≈100m)로 줄여서 저장한다 */
    public static BigDecimal round3(double value) {
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP);
    }

    /** 쉼터·등록 좌표 저장용 (소수 6자리, DDL DECIMAL(9,6)) */
    public static BigDecimal toDecimal(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
