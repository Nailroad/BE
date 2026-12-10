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
}
