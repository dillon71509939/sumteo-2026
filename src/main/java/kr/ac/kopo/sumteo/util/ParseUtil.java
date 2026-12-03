package kr.ac.kopo.sumteo.util;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 글자를 값으로 읽는 도구. 읽지 못하면 null(또는 빈 목록)을 돌려준다 — 없는 값을 지어내지 않는다.
 *   - 수집 F3: 공공데이터 원문의 운영시간 · 수용인원 · 좌표 읽기
 *   - 안내 F8: LLM 이 쓴 문장에서 시각 · 거리를 다시 읽어 내기 (지어낸 값이 섞였는지 검사하려고)
 */
public final class ParseUtil {

    /**
     * 시각 하나를 읽는 정규식 조각. 묶음 3개 = (오전|오후) · (시) · (분)
     *   (오전|오후)?          있으면 12시간 표기
     *   (\\d{1,2})            시
     *   "시" 또는 ":"         구분 글자 (없어도 된다 → "0900"). "9시 30분"처럼 띄어 쓴 분은 뒤에 "분"이 있을 때만 붙여 읽는다
     *   (\\d{2})?  분?        분
     */
    private static final String ONE = "(오전|오후)?\\s*(\\d{1,2})(?:\\s*시\\s*(?=\\d{2}\\s*분)|\\s*시|:)?(\\d{2})?\\s*분?";
    /** "시작 ~ 종료". 앞뒤에 숫자 · 점 · 빗금이 붙어 있으면 날짜("7.1~9.30", "7/1~9/30")이므로 건너뛴다 */
    private static final Pattern HOURS = Pattern.compile("(?<![\\d./])" + ONE + "\\s*[~\\-]\\s*" + ONE + "(?![\\d./])");
    private static final Pattern ONE_TIME = Pattern.compile("^" + ONE + "(?::\\d{2})?$");
    private static final Pattern NUMBER = Pattern.compile("(\\d[\\d,]*)");
    /** 문장 속의 시각: "9시", "9시 30분", "21:00". 뒤에 "간"이 오면("2시간") 시각이 아니다 */
    private static final Pattern TIME_IN_TEXT = Pattern.compile("(\\d{1,2})\\s*시(?!간)(?:\\s*(\\d{1,2})\\s*분)?|(\\d{1,2}):(\\d{2})");
    /** 문장 속의 거리: "42m", "360 미터", "1.2km" */
    private static final Pattern DISTANCE_IN_TEXT = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(km|킬로미터|m|미터)(?![A-Za-z])");

    private ParseUtil() {
    }

    /**
     * "9시~18시", "09:00-18:00", "9시 30분 ~ 오후 6시", "0900~2400" → [시작, 종료].
     * 종료가 시작보다 늦지 않으면(다음 날로 넘어가는 운영 등) null — 숨터는 하루 안의 운영시간만 다룬다.
     */
    public static LocalTime[] parseHours(String text) {
        if (text == null) {
            return null;
        }
        String t = text.replace('～', '~').replace('–', '-').replace("—", "-").trim();
        Matcher m = HOURS.matcher(t);
        if (!m.find()) {
            return null;
        }
        try {
            LocalTime open = toTime(m.group(1), m.group(2), m.group(3));
            LocalTime close = toTime(m.group(4), m.group(5), m.group(6));
            if (open == null || close == null || !close.isAfter(open)) {
                return null;
            }
            return new LocalTime[]{open, close};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 시 · 분 글자를 시각으로. 오후 6시 → 18:00, 오전 12시 → 00:00.
     * "24:00"(하루의 끝)은 LocalTime 에 없는 값이라 23:59 로 읽는다 — 문자에는 "자정"으로 적힌다 (TextUtil.koTime).
     * 25시 · 99분처럼 없는 시각이면 null.
     */
    private static LocalTime toTime(String ampm, String hour, String minute) {
        int h = Integer.parseInt(hour);
        int m = minute == null ? 0 : Integer.parseInt(minute);
        if ("오후".equals(ampm) && h < 12) {
            h += 12;
        }
        if ("오전".equals(ampm) && h == 12) {
            h = 0;
        }
        if (h == 24 && m == 0) {
            return LocalTime.of(23, 59);
        }
        if (h > 23 || m > 59) {
            return null;
        }
        return LocalTime.of(h, m);
    }

    /** "09:00", "9:00", "0900", "9시", "9시 30분", "오후 6시", "18:00:00" → 시각 */
    public static LocalTime parseTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher m = ONE_TIME.matcher(text.trim());
        return m.find() ? toTime(m.group(1), m.group(2), m.group(3)) : null;
    }

    /** 문장에 적힌 시각을 모두 찾는다: "밤 9시까지" → [9, 0], "21:30" → [21, 30]. 오전·오후는 가리지 않고 숫자만 돌려준다 */
    public static List<int[]> timesIn(String text) {
        List<int[]> found = new ArrayList<>();
        Matcher m = TIME_IN_TEXT.matcher(text);
        while (m.find()) {
            boolean spoken = m.group(1) != null;   // "9시 30분" 모양인가, "9:30" 모양인가
            int hour = Integer.parseInt(spoken ? m.group(1) : m.group(3));
            String minute = spoken ? m.group(2) : m.group(4);
            if (hour <= 24) {
                found.add(new int[]{hour, minute == null ? 0 : Integer.parseInt(minute)});
            }
        }
        return found;
    }

    /** 문장에 적힌 거리를 모두 미터로 찾는다: "약 42m" → 42, "1.2km" → 1200 */
    public static List<Integer> distancesIn(String text) {
        List<Integer> found = new ArrayList<>();
        Matcher m = DISTANCE_IN_TEXT.matcher(text);
        while (m.find()) {
            boolean kilo = m.group(2).startsWith("k") || m.group(2).startsWith("킬로");
            found.add((int) Math.round(Double.parseDouble(m.group(1)) * (kilo ? 1000 : 1)));
        }
        return found;
    }

    /** "300명", "약 120", "1,200" → 300 / 120 / 1200 */
    public static Integer parseCapacity(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = NUMBER.matcher(text);
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.parseInt(m.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Double parseDouble(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** CSV 한 줄을 칸으로 나눈다. 큰따옴표 안의 쉼표는 나누지 않는다 */
    public static List<String> splitCsv(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cell.append('"');   // "" → 따옴표 글자 하나
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }

    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** 글자가 max 보다 길면 잘라 낸다 (DB 칸 길이에 맞추기) */
    public static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }
}
