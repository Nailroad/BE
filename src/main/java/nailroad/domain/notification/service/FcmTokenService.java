package nailroad.domain.notification.service;

import jakarta.persistence.EntityManager;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.notification.repository.FcmTokenRepository;
import nailroad.domain.user.entity.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class FcmTokenService {

	private final EntityManager entityManager;
	private final FcmTokenRepository fcmTokenRepository;
	private final TransactionTemplate transactionTemplate;

	public void register(Long userId, String token) {
		if (reassign(userId, token)) {
			return;
		}
		try {
			// 동시 요청이 같은 토큰을 먼저 저장하면 unique 제약 위반으로 이 저장 트랜잭션만 롤백된다.
			transactionTemplate.executeWithoutResult(status -> fcmTokenRepository.save(FcmToken.builder()
				.user(entityManager.getReference(User.class, userId))
				.token(token)
				.build()));
		} catch (DataIntegrityViolationException exception) {
			// 먼저 저장된 토큰을 현재 사용자에게 연결한다.
			if (!reassign(userId, token)) {
				throw exception;
			}
		}
	}

	@Transactional
	public void unregister(Long userId, String token) {
		fcmTokenRepository.deleteByUserIdAndToken(userId, token);
	}

	@Transactional
	public void deleteInvalidTokens(Collection<String> tokens) {
		if (!tokens.isEmpty()) {
			fcmTokenRepository.deleteByTokens(tokens);
		}
	}

	private boolean reassign(Long userId, String token) {
		return Boolean.TRUE.equals(transactionTemplate.execute(status ->
			fcmTokenRepository.reassign(entityManager.getReference(User.class, userId), token) > 0));
	}
}
