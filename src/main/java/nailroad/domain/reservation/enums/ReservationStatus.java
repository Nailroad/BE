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
	CANCELLED_UNPAID;

	/** 시술 시각과 상관없이 아직 끝나지 않은 예약 상태 */
	public static final Set<ReservationStatus> IN_PROGRESS_STATUSES = Set.of(REQUESTED, DEPOSIT_PENDING,
		DEPOSIT_CONFIRMED, CHANGE_REQUESTED);
	/** 확정된 예약 상태. 시술 종료 시각이 지나야 끝난 것으로 본다. */
	public static final Set<ReservationStatus> SCHEDULED_STATUSES = Set.of(CONFIRMED, CHANGED);
	/** 거절·취소되어 시술 시각과 상관없이 끝난 예약 상태 */
	public static final Set<ReservationStatus> CLOSED_STATUSES = Set.of(REJECTED, CANCELLED, CANCELLED_UNPAID);
	/** 디자이너의 그 시간을 차지하는 예약 상태. 거절·취소되면 시간이 다시 비어 다른 고객이 신청할 수 있다. */
	public static final Set<ReservationStatus> TIME_OCCUPYING_STATUSES = Set.of(REQUESTED, DEPOSIT_PENDING,
		DEPOSIT_CONFIRMED, CHANGE_REQUESTED, CONFIRMED, CHANGED);
}
