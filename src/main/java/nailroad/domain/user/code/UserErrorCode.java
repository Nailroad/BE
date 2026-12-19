package nailroad.domain.user.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum UserErrorCode implements BaseErrorCode {
	ACTIVE_RESERVATION_EXISTS(HttpStatus.CONFLICT, "USER_ACTIVE_RESERVATION409",
		"진행 중인 예약이 있어 탈퇴할 수 없습니다. 예약을 먼저 취소해주세요."),
	REFUND_PENDING(HttpStatus.CONFLICT, "USER_REFUND_PENDING409", "환불이 끝나지 않은 예약이 있어 탈퇴할 수 없습니다."),
	SHOP_EXISTS(HttpStatus.CONFLICT, "USER_SHOP_OWNED409", "등록한 샵이 있어 탈퇴할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
