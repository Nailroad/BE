package nailroad.domain.user.repository;

import java.util.Optional;
import nailroad.domain.user.entity.LinkedSocialAccount;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LinkedSocialAccountRepository extends JpaRepository<LinkedSocialAccount, Long> {

	@Query("""
		select account.user from LinkedSocialAccount account
		where account.authProvider = :provider and account.providerUserId = :providerUserId
		""")
	Optional<User> findUser(@Param("provider") AuthProvider provider, @Param("providerUserId") String providerUserId);

	boolean existsByUser_IdAndAuthProvider(Long userId, AuthProvider authProvider);

	@Modifying
	@Query("delete from LinkedSocialAccount account where account.user.id = :userId")
	void deleteAllByUserId(@Param("userId") Long userId);
}
