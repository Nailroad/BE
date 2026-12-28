package nailroad.domain.estimate.entity;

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
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.estimate.enums.EstimateResponseStatus;
import nailroad.domain.shop.entity.Shop;

@Getter
@Entity
@Table(
	name = "estimate_response",
	uniqueConstraints = @UniqueConstraint(columnNames = {"estimate_id", "shop_id"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EstimateResponse {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "estimate_response_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "estimate_id", nullable = false)
	private Estimate estimate;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_id", nullable = false)
	private Shop shop;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private EstimateResponseStatus status;

	@Column(name = "price")
	private Integer price;

	@Column(name = "responsed_at")
	private LocalDateTime respondedAt;

	@Column(name = "shop_note")
	private String shopNote;

	@Column(name = "duration_times")
	private Integer durationTimes;

	/**
	 * 이 응답이 활성(진행 중)으로 남는 마지막 시각. 샵당 활성 요청 수는 이 시각으로 센다.
	 * PENDING: 요청 만료 시각(estimate.expiresAt)과 같다.
	 * PROPOSED: 사장님이 답변한 뒤 고객이 고를 수 있는 시각(답변 후 24시간, 마지막 희망 날짜 00:00 중 빠른 쪽).
	 */
	@Column(name = "expires_at")
	private LocalDateTime expiresAt;

	/** 사장님이 시술 불가로 거절한 사유 */
	@Column(name = "decline_reason", length = DECLINE_REASON_MAX_LENGTH)
	private String declineReason;

	public static final int DECLINE_REASON_MAX_LENGTH = 20;

	/** 사장님 견적서는 답변 후 24시간 안에 고객이 고르지 않으면 만료된다. */
	public static final long PROPOSAL_VALID_HOURS = 24;

	@Builder
	public EstimateResponse(Estimate estimate, Shop shop, EstimateResponseStatus status, LocalDateTime expiresAt) {
		this.estimate = estimate;
		this.shop = shop;
		this.status = status;
		this.expiresAt = expiresAt;
	}

	/**
	 * 사장님이 견적서를 보낸다. 만료 시각은 답변 후 24시간과 마지막 희망 날짜 00:00 중 빠른 시각이다.
	 * 시술일 당일 00:00이 되면 고를 수 있는 날짜가 남지 않기 때문이다.
	 */
	public void propose(int price, Integer durationTimes, String shopNote, LocalDateTime now) {
		if (status != EstimateResponseStatus.PENDING) {
			throw new IllegalStateException("대기 중인 견적 요청에만 견적서를 보낼 수 있습니다.");
		}
		LocalDateTime lastSelectableMoment = estimate.getPreferredSlots().stream()
			.map(PreferredSlot::date).max(LocalDate::compareTo).orElseThrow().atStartOfDay();
		LocalDateTime validUntil = now.plusHours(PROPOSAL_VALID_HOURS);
		this.status = EstimateResponseStatus.PROPOSED;
		this.price = price;
		this.durationTimes = durationTimes;
		this.shopNote = shopNote;
		this.respondedAt = now;
		this.expiresAt = validUntil.isBefore(lastSelectableMoment) ? validUntil : lastSelectableMoment;
	}

	/** 사장님이 시술 불가로 거절한다. 대기 중인 요청만 거절할 수 있다. */
	public void decline(String reason, LocalDateTime now) {
		if (status != EstimateResponseStatus.PENDING) {
			throw new IllegalStateException("대기 중인 견적 요청만 거절할 수 있습니다.");
		}
		this.status = EstimateResponseStatus.DECLINED;
		this.declineReason = reason;
		this.respondedAt = now;
	}

	/** 이 견적서로 신청한 예약을 사장님이 거절했다. 고객이 다시 고를 수 없게 견적도 거절로 바꾼다. */
	public void declineProposal() {
		this.status = EstimateResponseStatus.DECLINED;
	}

	/** 사장님이 답할 수 있는 요청인지: 대기 중이고 만료 시각이 지나지 않았다. */
	public boolean isAnswerable(LocalDateTime now) {
		return status == EstimateResponseStatus.PENDING && expiresAt != null && expiresAt.isAfter(now);
	}
}
