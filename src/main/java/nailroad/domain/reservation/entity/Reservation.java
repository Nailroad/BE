package nailroad.domain.reservation.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.estimate.entity.EstimateSchedule;
import nailroad.domain.reservation.enums.CancelledBy;
import nailroad.domain.reservation.enums.RefundAccountRequirement;
import nailroad.domain.reservation.enums.ReservationStatus;
import nailroad.domain.user.entity.User;
import nailroad.global.common.BaseEntity;

@Getter
@Entity
@Table(name = "reservation", indexes = @Index(name = "idx_reservation_status", columnList = "status"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "reservation_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "estimate_schedule_id", nullable = false)
	private EstimateSchedule estimateSchedule;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private ReservationStatus status;

	/** 고객이 고른 시술 시작 시각 */
	@Column(name = "starts_at", nullable = false)
	private LocalDateTime startsAt;

	/** 시술 시작 시각에 견적의 예상 소요 시간을 더한 시각 */
	@Column(name = "ends_at", nullable = false)
	private LocalDateTime endsAt;

	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	@Column(name = "cancelled_at")
	private LocalDateTime cancelledAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "cancelled_by")
	private CancelledBy cancelledBy;

	@Column(name = "cancel_reason")
	private String cancelReason;

	@Column(name = "reject_reason")
	private String rejectReason;

	@Builder
	public Reservation(
		User user,
		EstimateSchedule estimateSchedule,
		ReservationStatus status,
		LocalDateTime startsAt,
		LocalDateTime endsAt
	) {
		this.user = user;
		this.estimateSchedule = estimateSchedule;
		this.status = status;
		this.startsAt = startsAt;
		this.endsAt = endsAt;
	}

	/** 사장님이 승인해 고객의 예약금 입금을 기다린다. */
	public void approve() {
		this.status = ReservationStatus.DEPOSIT_PENDING;
	}

	/** 사장님이 거절한다. 사유는 선택이다. */
	public void reject(String reason) {
		this.status = ReservationStatus.REJECTED;
		this.rejectReason = reason;
	}

	/** 관리자가 고객의 예약금 입금을 확인하고 사장님께 송금했다. */
	public void confirmDeposit() {
		this.status = ReservationStatus.DEPOSIT_CONFIRMED;
	}

	/** 사장님이 예약금을 받은 것을 확인하고 예약을 최종 확정한다. */
	public void confirm(LocalDateTime confirmedAt) {
		this.status = ReservationStatus.CONFIRMED;
		this.confirmedAt = confirmedAt;
	}

	/** 예약을 취소한다. 미입금 취소는 CANCELLED_UNPAID, 그 외는 CANCELLED 상태를 넘긴다. */
	public void cancel(ReservationStatus cancelledStatus, CancelledBy cancelledBy, String reason,
		LocalDateTime cancelledAt) {
		this.status = cancelledStatus;
		this.cancelledBy = cancelledBy;
		this.cancelReason = reason;
		this.cancelledAt = cancelledAt;
	}

	/**
	 * 고객이 지금 취소하면 환불 계좌를 받아야 하는지 알려준다.
	 * 입금이 확인된 예약의 환불 기한은 시술 2일 전 23:59까지, 즉 시술 전날 00:00 전까지다.
	 */
	public RefundAccountRequirement refundAccountRequirement(LocalDateTime now) {
		return switch (status) {
			case DEPOSIT_PENDING -> RefundAccountRequirement.OPTIONAL;
			case DEPOSIT_CONFIRMED, CONFIRMED -> now.isBefore(startsAt.toLocalDate().minusDays(1).atStartOfDay())
				? RefundAccountRequirement.REQUIRED : RefundAccountRequirement.NONE;
			default -> RefundAccountRequirement.NONE;
		};
	}

	/** 시술 종료 시각이 지난 확정 예약을 시술 완료로 바꾼다. */
	public void complete() {
		this.status = ReservationStatus.COMPLETED;
	}
}
