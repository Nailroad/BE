package nailroad.domain.reservation.enums;

import java.util.EnumSet;
import java.util.Set;

/** 사장님 예약 목록의 상태 필터. 시술 완료(COMPLETED)는 전체에서만 나온다. */
public enum OwnerReservationFilter {
	/** 전체 */
	ALL(EnumSet.allOf(ReservationStatus.class)),
	/** 승인 대기 */
	REQUESTED(Set.of(ReservationStatus.REQUESTED)),
	/** 입금 대기 */
	DEPOSIT_PENDING(Set.of(ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED)),
	/** 예약 확정 */
	CONFIRMED(Set.of(ReservationStatus.CONFIRMED, ReservationStatus.CHANGE_REQUESTED, ReservationStatus.CHANGED)),
	/** 예약 취소 */
	CANCELLED(Set.of(ReservationStatus.REJECTED, ReservationStatus.CANCELLED, ReservationStatus.CANCELLED_UNPAID));

	private final Set<ReservationStatus> statuses;

	OwnerReservationFilter(Set<ReservationStatus> statuses) {
		this.statuses = statuses;
	}

	public Set<ReservationStatus> statuses() {
		return statuses;
	}
}
