package nailroad.domain.user.repository;

import java.time.Instant;
import nailroad.domain.user.entity.PhoneSendLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PhoneSendLogRepository extends JpaRepository<PhoneSendLog, Long> {

	long countByPhoneAndSentAtAfter(String phone, Instant since);

	long countByUserIdAndSentAtAfter(Long userId, Instant since);

	@Modifying
	@Query("delete from PhoneSendLog log where log.sentAt <= :cutoff")
	int deleteExpired(@Param("cutoff") Instant cutoff);
}
