package nailroad.domain.reservation.enums;

import java.util.Set;

public enum ReservationStatus {
	REQUESTED,
	DEPOSIT_PENDING,
	DEPOSIT_CONFIRMED,
	CONFIRMED,
	REJECTED,
	CHANGE_REQUESTED,
	CHANGED,
	CANCELLED,
	CANCELLED_UNPAID,
	COMPLETED;

	/**
	 * 진행 중인 예약 상태. 고객은 이 상태의 예약을 하나만 가질 수 있고, 이 예약은 디자이너의 그 시간을 차지한다.
	 * 거절·취소되거나 시술이 끝나면 시간이 다시 비어 다른 고객이 신청할 수 있다.
	 */
	public static final Set<ReservationStatus> ACTIVE_STATUSES = Set.of(REQUESTED, DEPOSIT_PENDING,
		DEPOSIT_CONFIRMED, CHANGE_REQUESTED, CONFIRMED, CHANGED);
	/** 사장님이 아직 확정하지 않은 상태. 시술 시작 시각까지 확정되지 않으면 자동 취소한다. */
	public static final Set<ReservationStatus> UNCONFIRMED_STATUSES = Set.of(REQUESTED, DEPOSIT_PENDING,
		DEPOSIT_CONFIRMED);
	/** 확정된 예약 상태. 시술 종료 시각이 지나면 시술 완료(COMPLETED)가 된다. */
	public static final Set<ReservationStatus> SCHEDULED_STATUSES = Set.of(CONFIRMED, CHANGED);
	/** 거절·취소되었거나 시술이 끝난 예약 상태 */
	public static final Set<ReservationStatus> CLOSED_STATUSES = Set.of(REJECTED, CANCELLED, CANCELLED_UNPAID,
		COMPLETED);
}
