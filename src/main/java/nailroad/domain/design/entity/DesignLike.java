package nailroad.domain.design.entity;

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
import nailroad.global.common.BaseCreatedEntity;

@Getter
@Entity
@Table(
	name = "design_like",
	uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "design_id"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
/** 회원의 디자인 좋아요. 행이 있으면 좋아요한 상태다. */
public class DesignLike extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "design_like_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "design_id", nullable = false)
	private Design design;

	@Builder
	public DesignLike(User user, Design design) {
		this.user = user;
		this.design = design;
	}
}
