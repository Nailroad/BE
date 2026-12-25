package nailroad.domain.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.global.common.BaseEntity;

/** 처음 가입한 소셜 계정(User에 저장) 외에, 같은 회원에게 추가로 연결된 소셜 계정. */
@Getter
@Entity
@Table(name = "linked_social_account", uniqueConstraints = {
	@UniqueConstraint(name = "uk_linked_social_account_provider", columnNames = {"auth_provider", "provider_user_id"}),
	@UniqueConstraint(name = "uk_linked_social_account_user", columnNames = {"user_id", "auth_provider"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LinkedSocialAccount extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "linked_social_account_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Enumerated(EnumType.STRING)
	@Column(name = "auth_provider", nullable = false)
	private AuthProvider authProvider;

	@Column(name = "provider_user_id", nullable = false)
	private String providerUserId;

	public LinkedSocialAccount(User user, AuthProvider authProvider, String providerUserId) {
		this.user = user;
		this.authProvider = authProvider;
		this.providerUserId = providerUserId;
	}
}
