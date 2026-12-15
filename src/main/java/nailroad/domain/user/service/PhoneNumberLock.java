package nailroad.domain.user.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** PostgreSQL 트랜잭션 잠금으로 번호별 발송 및 가입 확정을 직렬화한다. */
@Component
@RequiredArgsConstructor
public class PhoneNumberLock {
	private final EntityManager entityManager;

	public void lock(String phone) {
		entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:phone, 0))")
			.setParameter("phone", phone)
			.getSingleResult();
	}
}
