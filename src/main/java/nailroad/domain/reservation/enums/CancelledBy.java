package nailroad.domain.reservation.enums;

/** 예약을 취소한 주체. 환불 기준과 알림 대상을 정할 때 쓴다. */
public enum CancelledBy {
	CUSTOMER,
	OWNER,
	ADMIN,
	SYSTEM
}
