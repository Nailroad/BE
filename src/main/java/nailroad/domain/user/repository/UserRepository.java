package nailroad.domain.user.repository;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
	Optional<User> findByAuthProviderAndProviderUserId(AuthProvider authProvider, String providerUserId);
	boolean existsByPhoneAndIdNot(String phone, Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select user from User user where user.id = :id")
	Optional<User> findByIdForUpdate(@Param("id") Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select user from User user where user.phone = :phone")
	Optional<User> findByPhoneForUpdate(@Param("phone") String phone);

	/** 앞서 실행한 벌크 쿼리와 순서를 맞추기 위해 바로 실행되는 삭제 쿼리를 쓴다. */
	@Modifying
	@Query("delete from User user where user.id = :id")
	void deleteRowById(@Param("id") Long id);
}
