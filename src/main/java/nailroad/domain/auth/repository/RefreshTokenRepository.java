package nailroad.domain.auth.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import nailroad.domain.auth.entity.RefreshToken;
import nailroad.domain.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
	Optional<RefreshToken> findByTokenHash(String tokenHash);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select token from RefreshToken token where token.tokenHash = :tokenHash")
	Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

	@Modifying
	@Query("DELETE FROM RefreshToken token WHERE token.user.id = :userId")
	void deleteAllByUserId(@Param("userId") Long userId);

	@Modifying
	@Query("UPDATE RefreshToken token SET token.user = :to WHERE token.user.id = :fromUserId")
	void moveAll(@Param("fromUserId") Long fromUserId, @Param("to") User to);
}
