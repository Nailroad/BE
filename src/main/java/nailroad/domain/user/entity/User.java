package nailroad.domain.user.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.common.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.StringUtils;

@Getter
@Entity
@Table(
	name = "\"user\"",
	uniqueConstraints = {
		@UniqueConstraint(columnNames = {"auth_provider", "provider_user_id"}),
		@UniqueConstraint(name = "uk_user_phone", columnNames = {"phone"})
	}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "user_id")
	private Long id;

	@Column(name = "provider_user_id", nullable = false)
	private String providerUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "auth_provider", nullable = false)
	private AuthProvider authProvider;

	@Column(name = "name")
	private String name;

	@Column(name = "phone")
	private String phone;

	@Enumerated(EnumType.STRING)
	@Column(name = "account_type")
	private AccountType accountType;

	@Column(name = "onboarding_completed_at")
	private LocalDateTime onboardingCompletedAt;

	@Column(name = "longitude", precision = 10, scale = 7)
	private BigDecimal longitude;

	@Column(name = "latitude", precision = 10, scale = 7)
	private BigDecimal latitude;

	@Column(name = "email")
	private String email;

	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	/** 온보딩 취향 선택에서 고른 사진들의 해시태그 코드(FilterOption). 맞춤형 네일 추천에 쓰고, 고르지 않았으면 null이다. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "preferred_tag_names")
	private List<String> preferredTagNames;

	@Column(name = "push_enabled", nullable = false)
	private boolean pushEnabled;

	@Builder
	public User(
		String providerUserId,
		AuthProvider authProvider,
		String name,
		String phone,
		AccountType accountType,
		BigDecimal longitude,
		BigDecimal latitude,
		String email,
		boolean pushEnabled
	) {
		this.providerUserId = providerUserId;
		this.authProvider = authProvider;
		this.name = name;
		this.phone = phone;
		this.accountType = accountType;
		this.longitude = longitude;
		this.latitude = latitude;
		this.email = email;
		this.pushEnabled = pushEnabled;
	}

	public void changePushEnabled(boolean pushEnabled) {
		this.pushEnabled = pushEnabled;
	}

	public void changePreferredTagNames(Collection<String> tagNames) {
		this.preferredTagNames = List.copyOf(tagNames);
	}

	/** 사장님에게 보여줄 고객 이름. 카카오 닉네임이 없어 이름이 비어 있으면 "고객"으로 표시한다. */
	public String getCustomerDisplayName() {
		return StringUtils.hasText(name) ? name : "고객";
	}

	/** 회원가입 마지막 단계에서 유형·전화번호를 한 번에 확정한다. 이후에는 변경할 수 없다. */
	/** 응답(onboardingComplete)과 권한(ROLE_ONBOARDING) 판단에 같은 기준을 쓴다. */
	public boolean isOnboardingComplete() {
		return onboardingCompletedAt != null && accountType != null;
	}

	/** 개인정보를 지우고 카카오 식별값을 바꿔, 같은 카카오 계정으로 다시 로그인하면 새 계정으로 가입되게 한다. */
	public void withdraw(LocalDateTime withdrawnAt) {
		if (deletedAt != null) {
			throw new IllegalStateException("User already withdrawn");
		}
		this.deletedAt = withdrawnAt;
		this.providerUserId = "withdrawn:" + id;
		this.name = null;
		this.phone = null;
		this.email = null;
		this.longitude = null;
		this.latitude = null;
		this.preferredTagNames = null;
		this.pushEnabled = false;
	}

	/** 가입을 완료한다. 카카오 닉네임으로 저장된 이름을 회원이 입력한 이름으로 바꾼다. */
	public void completeOnboarding(AccountType accountType, String name, String phone, LocalDateTime completedAt) {
		if (accountType == null || onboardingCompletedAt != null) {
			throw new IllegalStateException("Onboarding cannot be completed");
		}
		this.accountType = accountType;
		this.name = name;
		this.phone = phone;
		this.onboardingCompletedAt = completedAt;
	}
}
