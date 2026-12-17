package nailroad.domain.notification.repository;

import java.util.Collection;
import java.util.List;
import nailroad.domain.notification.entity.FcmToken;
import nailroad.domain.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FcmTokenRepository extends JpaRepository<FcmToken, Long> {

	/** 푸시를 켠 사용자의 기기 토큰만 돌려준다. 푸시를 껐으면 빈 목록 */
	@Query("SELECT fcmToken.token FROM FcmToken fcmToken WHERE fcmToken.user.id = :userId AND fcmToken.user.pushEnabled = true")
	List<String> findPushTokens(@Param("userId") Long userId);

	/** 이미 등록된 토큰을 요청한 사용자에게 연결하고, 갱신한 행 수를 돌려준다. 0이면 아직 등록되지 않은 토큰이다. */
	@Modifying
	@Query("""
		UPDATE FcmToken fcmToken
		SET fcmToken.user = :user, fcmToken.updatedAt = LOCAL DATETIME
		WHERE fcmToken.token = :token
		""")
	int reassign(@Param("user") User user, @Param("token") String token);

	@Modifying
	@Query("DELETE FROM FcmToken fcmToken WHERE fcmToken.user.id = :userId AND fcmToken.token = :token")
	void deleteByUserIdAndToken(@Param("userId") Long userId, @Param("token") String token);

	@Modifying
	@Query("DELETE FROM FcmToken fcmToken WHERE fcmToken.user.id = :userId")
	void deleteAllByUserId(@Param("userId") Long userId);

	@Modifying
	@Query("DELETE FROM FcmToken fcmToken WHERE fcmToken.token IN :tokens")
	void deleteByTokens(@Param("tokens") Collection<String> tokens);
}
