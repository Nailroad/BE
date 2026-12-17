package nailroad.domain.user.service;

import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import nailroad.domain.user.repository.PhoneSendLogRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class PhoneSendLogCleanup {
	private static final Duration RETENTION = Duration.ofHours(24);
	private final PhoneSendLogRepository repository;

	@Transactional
	@Scheduled(cron = "0 15 * * * *")
	public void deleteExpired() {
		repository.deleteExpired(Instant.now().minus(RETENTION));
	}
}
