package nailroad.domain.reservation.enums;

/** 고객이 예약을 취소할 때 환불 계좌를 받아야 하는지 */
public enum RefundAccountRequirement {
	/** 돌려받을 예약금이 없어 받지 않는다. */
	NONE,
	/** 입금 확인 전이라, 이미 입금한 고객만 입력한다. */
	OPTIONAL,
	/** 입금이 확인됐고 환불 기한 전이라 반드시 입력한다. */
	REQUIRED
}
