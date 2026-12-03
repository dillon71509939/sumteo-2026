package kr.ac.kopo.sumteo.jwt;

import io.jsonwebtoken.io.Decoders;
import kr.ac.kopo.sumteo.util.HashUtil;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * (숨터 추가) 부모님 문자에 넣는 링크 토큰. 부모님은 계정이 없어서 주소 /w/{token} 의 토큰이 신분증 역할을 한다.
 *
 *  - "부모님 번호 : 특보 번호 : 지역 버전" 글자에 서버 비밀키(jwt.secret)로 도장(HMAC)을 찍어 만든다.
 *  - 같은 안내면 언제 계산해도 같은 값 → 격상으로 문자를 다시 보내도 먼저 받은 문자의 링크가 그대로 열린다.
 *  - 비밀키를 모르면 만들 수 없다 → 남의 안내 주소를 추측할 수 없다.
 *  - DB(guidance_case.web_token_hash)에는 이 토큰의 SHA-256 만 저장한다 → DB 를 봐도 링크를 알 수 없다.
 */
@Component
public class WebLinkTokenUtil implements InitializingBean {

    @Value("${jwt.secret}")
    private String secret;

    private byte[] keyBytes;

    @Override
    public void afterPropertiesSet() {
        keyBytes = Decoders.BASE64.decode(secret);
    }

    public String createToken(Long elderId, Long riskEventId, Integer regionRevision) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyBytes, "HmacSHA256"));
            byte[] signed = mac.doFinal(("w:" + elderId + ":" + riskEventId + ":" + regionRevision).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(signed, 18)); // 18바이트 = 24글자
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** DB 에 저장하거나 찾을 때 쓰는 값 */
    public static String hash(String token) {
        return HashUtil.sha256(token);
    }
}
