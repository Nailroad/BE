package nailroad.global.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서비스 기준 시간대(한국)의 시계. 서버(컨테이너) 시간대가 UTC여도 "오늘"을 한국 날짜로 판단한다.
 * 테스트에서는 Clock.fixed(...)로 바꿔 넣는다.
 */
@Configuration
public class ClockConfig {

	public static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

	@Bean
	public Clock clock() {
		return Clock.system(SERVICE_ZONE);
	}
}
