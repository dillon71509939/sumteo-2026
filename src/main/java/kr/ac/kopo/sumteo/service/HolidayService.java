package kr.ac.kopo.sumteo.service;

import jakarta.annotation.PostConstruct;
import kr.ac.kopo.sumteo.client.PublicDataClient;
import kr.ac.kopo.sumteo.constant.DayCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 오늘이 평일·토·일·공휴일 중 무엇인지 알려 준다 (시간표의 day_code 를 고를 때 쓴다).
 * 공휴일은 설정 파일의 목록 + (인증키가 있으면) 특일 API. API 는 달마다 한 번만 부르고 기억해 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidayService {

    private final PublicDataClient publicDataClient;

    /** 설정의 공휴일 목록 글자 "2026-12-25,2027-01-01" */
    @Value("${sumteo.public-data.holidays}")
    private String holidaysText;

    private final Set<LocalDate> configuredHolidays = new HashSet<>();

    /** 스프링이 @Value 를 채운 뒤 한 번: 쉼표로 나눠 날짜로 바꿔 둔다 */
    @PostConstruct
    void loadConfiguredHolidays() {
        for (String day : holidaysText.split(",")) {
            if (!day.isBlank()) {
                configuredHolidays.add(LocalDate.parse(day.trim()));
            }
        }
    }

    /** "2026-11" → 그 달의 공휴일. 한 번 받아 온 달은 다시 부르지 않는다 */
    private final Map<String, Set<LocalDate>> monthCache = new ConcurrentHashMap<>();
    /**
     * 특일 API 가 실패하면 이 시각까지는 다시 부르지 않는다.
     * 추천할 때 쉼터마다 "오늘이 무슨 요일인가"를 물어보므로, 실패할 때마다 다시 부르면 추천이 그만큼 느려진다.
     * 그렇다고 실패를 "공휴일 없음"으로 계속 기억해 두면 API 가 되살아나도 모른다 → 10분 뒤에 다시 물어본다.
     */
    private volatile LocalDateTime retryAfter = LocalDateTime.MIN;

    public DayCode dayCode(LocalDate date) {
        if (isHoliday(date)) {
            return DayCode.HOLIDAY;
        }
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            return DayCode.SAT;
        }
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return DayCode.SUN;
        }
        return DayCode.WEEKDAY;
    }

    private boolean isHoliday(LocalDate date) {
        if (configuredHolidays.contains(date)) {
            return true;
        }
        if (!publicDataClient.enabled()) {
            return false;
        }
        String month = date.getYear() + "-" + date.getMonthValue();
        Set<LocalDate> holidays = monthCache.get(month);
        if (holidays == null) {
            if (LocalDateTime.now().isBefore(retryAfter)) {
                return false;                                  // 조금 전에 실패했다 → 설정 목록만으로 판단
            }
            try {
                holidays = publicDataClient.holidays(date.getYear(), date.getMonthValue());
                monthCache.put(month, holidays);               // 받아 왔을 때만 기억한다
            } catch (RuntimeException e) {
                log.warn("[특일 API 실패 — 설정 목록만 사용, 10분 뒤 다시 시도] {}", PublicDataClient.reasonOf(e));
                retryAfter = LocalDateTime.now().plusMinutes(10);
                return false;
            }
        }
        return holidays.contains(date);
    }
}
