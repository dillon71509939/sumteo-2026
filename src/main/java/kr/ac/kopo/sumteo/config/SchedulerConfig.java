package kr.ac.kopo.sumteo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** @Scheduled 켜기: scheduler 폴더의 "1분마다 도는 일"이 이 설정이 있어야 실행된다 */
@Configuration
@EnableScheduling
public class SchedulerConfig {
}
