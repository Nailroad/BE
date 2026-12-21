package nailroad.domain.admin.enums;

import java.util.Set;
import nailroad.domain.reservation.enums.ReservationStatus;

/** 관리자 예약 내역 탭 */
public enum AdminReservationTab {
	/** 승인 대기 */
	REQUESTED(Set.of(ReservationStatus.REQUESTED)),
	/** 확정 대기 */
	CONFIRM_PENDING(Set.of(ReservationStatus.DEPOSIT_PENDING, ReservationStatus.DEPOSIT_CONFIRMED)),
	/** 예약 확정 */
	CONFIRMED(Set.of(ReservationStatus.CONFIRMED, ReservationStatus.CHANGE_REQUESTED, ReservationStatus.CHANGED)),
	/** 예약 종료 */
	CLOSED(ReservationStatus.CLOSED_STATUSES);

	private final Set<ReservationStatus> statuses;

	AdminReservationTab(Set<ReservationStatus> statuses) {
		this.statuses = statuses;
	}

	public Set<ReservationStatus> statuses() {
		return statuses;
	}
}
