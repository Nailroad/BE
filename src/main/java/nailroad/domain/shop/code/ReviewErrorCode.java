package nailroad.domain.shop.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReviewErrorCode implements BaseErrorCode {

	RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW_RESERVATION_NOT_FOUND404", "리뷰를 쓸 예약을 찾을 수 없습니다."),
	NOT_COMPLETED(HttpStatus.CONFLICT, "REVIEW_NOT_COMPLETED409", "시술이 끝난 예약에만 리뷰를 쓸 수 있습니다."),
	ALREADY_WRITTEN(HttpStatus.CONFLICT, "REVIEW_ALREADY_WRITTEN409", "이미 리뷰를 쓴 예약입니다."),
	INVALID_IMAGE_KEY(HttpStatus.BAD_REQUEST, "REVIEW_INVALID_IMAGE_KEY400", "리뷰에 사용할 수 없는 이미지 키입니다."),
	DUPLICATE_IMAGE_KEY(HttpStatus.BAD_REQUEST, "REVIEW_DUPLICATE_IMAGE_KEY400", "같은 사진을 두 번 첨부할 수 없습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
