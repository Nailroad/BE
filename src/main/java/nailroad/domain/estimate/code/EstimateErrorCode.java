package nailroad.domain.estimate.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum EstimateErrorCode implements BaseErrorCode {

	IMAGE_SOURCE_INVALID(HttpStatus.BAD_REQUEST, "ESTIMATE_IMAGE_SOURCE400",
		"디자인 ID와 업로드 이미지 키 중 하나만 보내주세요."),
	INVALID_IMAGE_KEY(HttpStatus.BAD_REQUEST, "ESTIMATE_INVALID_IMAGE_KEY400", "견적 요청에 사용할 수 없는 이미지 키입니다."),
	TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "ESTIMATE_TARGET_REQUIRED400", "견적을 요청할 샵 또는 지역을 선택해 주세요."),
	SAME_DAY_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "ESTIMATE_SAME_DAY400",
		"당일 예약은 전화로만 가능합니다. 내일 이후 날짜를 선택해 주세요."),
	DUPLICATE_SLOT_DATE(HttpStatus.BAD_REQUEST, "ESTIMATE_DUPLICATE_DATE400", "같은 날짜를 두 번 선택할 수 없습니다."),
	INVALID_SLOT_TIME(HttpStatus.BAD_REQUEST, "ESTIMATE_INVALID_TIME400", "시간은 1시간 단위로 선택해 주세요."),
	SHOP_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "ESTIMATE_SHOP_NOT_AVAILABLE404", "견적을 요청할 수 있는 샵이 아닙니다."),
	OWN_SHOP(HttpStatus.BAD_REQUEST, "ESTIMATE_OWN_SHOP400", "내 샵에는 견적을 요청할 수 없습니다."),
	OUTSIDE_BUSINESS_HOURS(HttpStatus.BAD_REQUEST, "ESTIMATE_OUTSIDE_BUSINESS_HOURS400",
		"샵의 휴무일이나 영업시간 밖의 일정이 있습니다. 영업시간 안에서 선택해 주세요."),
	REGION_NOT_SUPPORTED(HttpStatus.NOT_IMPLEMENTED, "ESTIMATE_REGION501", "여러 샵 요청은 아직 지원하지 않습니다.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
