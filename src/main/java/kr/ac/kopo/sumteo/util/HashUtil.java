package kr.ac.kopo.sumteo.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/** 글자를 고정 길이의 지문(해시)으로 바꾸는 도구. 같은 글자면 항상 같은 지문이 나온다 */
public final class HashUtil {

    private HashUtil() {
    }

    /** SHA-256 → 16진수 64글자. 원문 내용 비교(record_hash), 링크 토큰 보관(web_token_hash)에 쓴다 */
    public static String sha256(String text) {
        return digest("SHA-256", text);
    }

    /** 시설번호가 없는 원문에 붙일 짧은 키(12글자). 이름+주소로 만들어 다음 수신 때 같은 시설을 알아본다 */
    public static String shortKey(String text) {
        return digest("MD5", text).substring(0, 12);
    }

    private static String digest(String algorithm, String text) {
        try {
            byte[] bytes = MessageDigest.getInstance(algorithm).digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
