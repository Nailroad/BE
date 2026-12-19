package nailroad.domain.reservation.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReservationErrorCode implements BaseErrorCode {

	INVALID_START_TIME(HttpStatus.BAD_REQUEST, "RESERVATION_INVALID_START_TIME400", "예약 시작 시간은 30분 단위로 선택해 주세요."),
	OUT_OF_SCHEDULE(HttpStatus.BAD_REQUEST, "RESERVATION_OUT_OF_SCHEDULE400", "시술이 샵에서 제안한 시간 안에 끝나도록 선택해 주세요."),
	SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "RESERVATION_SCHEDULE_NOT_FOUND404", "예약할 일정을 찾을 수 없습니다."),
	NOT_RESERVABLE(HttpStatus.CONFLICT, "RESERVATION_NOT_RESERVABLE409", "예약할 수 없는 견적입니다."),
	SAME_DAY_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "RESERVATION_SAME_DAY400",
		"당일 예약은 전화로만 가능합니다. 내일 이후 날짜를 선택해 주세요."),
	PROPOSAL_EXPIRED(HttpStatus.CONFLICT, "RESERVATION_PROPOSAL_EXPIRED409", "견적 유효기간이 지나 예약할 수 없습니다."),
	REJECTED_PROPOSAL(HttpStatus.CONFLICT, "RESERVATION_REJECTED_PROPOSAL409",
		"샵에서 예약을 거절한 견적이라 다시 신청할 수 없습니다."),
	TIME_TAKEN(HttpStatus.CONFLICT, "RESERVATION_TIME_TAKEN409", "이미 예약된 시간입니다. 다른 시간을 선택해 주세요."),
	ACTIVE_RESERVATION_EXISTS(HttpStatus.CONFLICT, "RESERVATION_ACTIVE_EXISTS409",
		"이미 진행 중인 예약이 있습니다. 예약이 끝나거나 취소된 뒤 다시 신청해 주세요."),
	RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND404", "예약을 찾을 수 없습니다."),
	INVALID_STATUS(HttpStatus.CONFLICT, "RESERVATION_INVALID_STATUS409", "이미 처리된 예약입니다."),
	DECISION_EXPIRED(HttpStatus.CONFLICT, "RESERVATION_DECISION_EXPIRED409",
		"승인 기한이 지나 처리할 수 없는 예약입니다."),
	DEPOSIT_EXPIRED(HttpStatus.CONFLICT, "RESERVATION_DEPOSIT_EXPIRED409", "입금 기한이 지나 입금을 확인할 수 없는 예약입니다."),
	CONFIRM_EXPIRED(HttpStatus.CONFLICT, "RESERVATION_CONFIRM_EXPIRED409", "시술 시작 시각이 지나 확정할 수 없는 예약입니다."),
	CANCEL_EXPIRED(HttpStatus.CONFLICT, "RESERVATION_CANCEL_EXPIRED409", "시술 시작 시각이 지나 취소할 수 없는 예약입니다."),
	REFUND_ACCOUNT_REQUIRED(HttpStatus.BAD_REQUEST, "RESERVATION_REFUND_ACCOUNT_REQUIRED400",
		"예약금을 돌려받을 계좌를 입력해 주세요."),
	NOT_REFUNDABLE(HttpStatus.CONFLICT, "RESERVATION_NOT_REFUNDABLE409", "환불 대상이 아닌 예약입니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
