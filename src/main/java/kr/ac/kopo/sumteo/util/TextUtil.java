package kr.ac.kopo.sumteo.util;

import java.time.LocalTime;

/** 안내 문장을 만들 때 쓰는 한글 도구 + 전화번호 다듬기 */
public final class TextUtil {

    private TextUtil() {
    }

    /** 받침에 따라 조사를 고른다: josa("도서관","이","가") → "이", josa("경보","이","가") → "가" */
    public static String josa(String word, String withBatchim, String withoutBatchim) {
        if (word == null || word.isEmpty()) {
            return withoutBatchim;
        }
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return withoutBatchim;                                           // 한글이 아니면 받침 없는 쪽
        }
        return (last - 0xAC00) % 28 != 0 ? withBatchim : withoutBatchim;     // 종성 번호가 0 이 아니면 받침 있음
    }

    /**
     * 시각을 말하듯이 적는다 (기획안 6-1: "숫자는 말로"). 09:00 → "오전 9시", 18:00 → "저녁 6시", 22:30 → "밤 10시 30분"
     * 23:59 는 "자정" — 원문의 24:00(하루의 끝)을 ParseUtil 이 23:59 로 읽어 두기 때문이다.
     * 화면의 common.js hm() 과 같은 규칙이다 — 문자와 화면에 같은 글자가 나와야 한다.
     */
    public static String koTime(LocalTime time) {
        if (time == null) {
            return "미상";
        }
        if (time.getHour() == 23 && time.getMinute() == 59) {
            return "자정";
        }
        int hour = time.getHour();
        String part = hour < 6 ? "새벽" : hour < 12 ? "오전" : hour == 12 ? "낮" : hour < 18 ? "오후" : hour < 21 ? "저녁" : "밤";
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        return part + " " + hour12 + "시" + (time.getMinute() == 0 ? "" : " " + time.getMinute() + "분");
    }

    /**
     * LLM 에 보내는 글에서 전화번호를 가린다 (기획안 6-2 입력 마스킹 · 규칙 11 — llm_execution.input_masked).
     * 휴대전화(010-1234-5678 · 01012345678)와 지역번호가 붙은 일반 전화(032-123-4567)를 찾는다.
     */
    public static String maskPhone(String text) {
        return text == null ? null
                : text.replaceAll("(?<!\\d)(01[016789][- .]?\\d{3,4}[- .]?\\d{4}|0\\d{1,2}[- .]\\d{3,4}[- .]\\d{4})(?!\\d)", "(전화번호)");
    }

    /** 목록 화면용: 번호 가운데를 가린다. 01012345678 · 010-1234-5678 → 010-****-5678. 번호가 없거나 너무 짧으면 null */
    public static String hidePhoneMiddle(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        return digits.length() < 8 ? null : digits.substring(0, 3) + "-****-" + digits.substring(digits.length() - 4);
    }

    /**
     * 휴대전화 번호를 한 가지 모양으로: "01099990000", "010 9999 0000", "010-9999-0000" → "010-9999-0000".
     * 저장할 때와 찾을 때 둘 다 이 모양으로 맞춘다 — 그래야 추가 보호자가 번호를 어떻게 치든 같은 부모님을 찾는다.
     * (모양 검사는 DTO 의 @Pattern 이 먼저 한다. 여기는 통과한 값을 다듬기만 한다)
     */
    public static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 10) {
            return phone.trim();
        }
        return digits.substring(0, 3) + "-" + digits.substring(3, digits.length() - 4) + "-" + digits.substring(digits.length() - 4);
    }
}
