package nailroad.domain.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.user.entity.User;
import nailroad.global.common.BaseEntity;

@Getter
@Entity
@Table(name = "fcm_token", uniqueConstraints = @UniqueConstraint(columnNames = "token"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FcmToken extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "fcm_token_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** 기기 하나의 토큰은 한 사용자에게만 연결한다(사용자는 기기마다 여러 토큰을 가질 수 있다). 다른 계정으로 로그인하면 그 계정으로 옮긴다. */
	@Column(name = "token", nullable = false, length = 1024)
	private String token;

	@Builder
	public FcmToken(User user, String token) {
		this.user = user;
		this.token = token;
	}
}
