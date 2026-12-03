package kr.ac.kopo.sumteo;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

/**
 * 숨터 서버 시작점. main 한 줄로 서버가 켜진다.
 * @SpringBootApplication 이 붙은 이 패키지(kr.ac.kopo.sumteo) 아래의 @RestController · @Service · @Repository 를 모두 찾아 등록한다.
 */
@SpringBootApplication
public class SumteoApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(SumteoApiApplication.class, args);
    }

    /** 서버가 어느 PC에서 돌든 시간 계산은 한국 시간으로 한다 (DDL 규칙 11: DB와 Java는 같은 시간 기준) */
    @PostConstruct
    void started() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
    }
}
