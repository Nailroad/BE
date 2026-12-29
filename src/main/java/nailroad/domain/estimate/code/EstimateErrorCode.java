package nailroad.domain.estimate.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum EstimateErrorCode implements BaseErrorCode {

	NOT_FOUND(HttpStatus.NOT_FOUND, "ESTIMATE_NOT_FOUND404", "견적 요청을 찾을 수 없습니다."),
	NOT_ANSWERABLE(HttpStatus.CONFLICT, "ESTIMATE_NOT_ANSWERABLE409", "이미 답변했거나 만료된 견적 요청입니다."),
	PROPOSAL_DATE_NOT_REQUESTED(HttpStatus.BAD_REQUEST, "ESTIMATE_PROPOSAL_DATE400",
		"고객이 요청한 희망 날짜에만 예약 가능 일정을 보낼 수 있습니다."),
	PROPOSAL_DATE_PASSED(HttpStatus.BAD_REQUEST, "ESTIMATE_PROPOSAL_DATE_PASSED400",
		"오늘이나 지난 날짜로는 예약 가능 일정을 보낼 수 없습니다."),
	SCHEDULE_TOO_SHORT(HttpStatus.BAD_REQUEST, "ESTIMATE_SCHEDULE_TOO_SHORT400",
		"예상 소요 시간 동안 시술할 수 없는 일정이 있습니다. 예약은 정시·30분에 시작하므로 그 시각부터 소요 시간이 들어가야 합니다."),
	DESIGNER_NOT_FOUND(HttpStatus.NOT_FOUND, "ESTIMATE_DESIGNER_NOT_FOUND404", "샵에 등록된 디자이너가 아닙니다."),

	IMAGE_SOURCE_INVALID(HttpStatus.BAD_REQUEST, "ESTIMATE_IMAGE_SOURCE400",
		"디자인 ID와 업로드 이미지 키 중 하나만 보내주세요."),
	DESIGN_SHOP_ONLY(HttpStatus.BAD_REQUEST, "ESTIMATE_DESIGN_SHOP_ONLY400",
		"디자인 견적은 디자인을 올린 샵에만 요청할 수 있습니다."),
	INVALID_IMAGE_KEY(HttpStatus.BAD_REQUEST, "ESTIMATE_INVALID_IMAGE_KEY400", "견적 요청에 사용할 수 없는 이미지 키입니다."),
	TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "ESTIMATE_TARGET_REQUIRED400", "견적을 요청할 샵 또는 지역을 선택해 주세요."),
	SAME_DAY_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "ESTIMATE_SAME_DAY400",
		"당일 예약은 전화로만 가능합니다. 내일 이후 날짜를 선택해 주세요."),
	SLOT_DATE_TOO_FAR(HttpStatus.BAD_REQUEST, "ESTIMATE_SLOT_DATE_TOO_FAR400",
		"희망 일정은 내일부터 14일 후까지 선택해 주세요."),
	DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "ESTIMATE_DAILY_LIMIT429",
		"견적 요청은 하루 5건까지 가능합니다. 내일 다시 요청해 주세요."),
	SHOP_ACTIVE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "ESTIMATE_SHOP_ACTIVE_LIMIT409",
		"진행 중인 견적 요청이 이미 2건 있는 샵에는 더 요청할 수 없습니다."),
	DUPLICATE_SLOT_DATE(HttpStatus.BAD_REQUEST, "ESTIMATE_DUPLICATE_DATE400", "같은 날짜를 두 번 선택할 수 없습니다."),
	OVERLAPPING_SLOT(HttpStatus.BAD_REQUEST, "ESTIMATE_OVERLAPPING_SLOT400",
		"같은 날짜에 겹치는 시간이 있습니다. 겹치지 않게 선택해 주세요."),
	INVALID_SLOT_TIME(HttpStatus.BAD_REQUEST, "ESTIMATE_INVALID_TIME400", "시간은 1시간 단위로 선택해 주세요."),
	SHOP_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "ESTIMATE_SHOP_NOT_AVAILABLE404", "견적을 요청할 수 있는 샵이 아닙니다."),
	OWN_SHOP(HttpStatus.BAD_REQUEST, "ESTIMATE_OWN_SHOP400", "내 샵에는 견적을 요청할 수 없습니다."),
	OUTSIDE_BUSINESS_HOURS(HttpStatus.BAD_REQUEST, "ESTIMATE_OUTSIDE_BUSINESS_HOURS400",
		"샵의 휴무일이나 영업시간 밖의 일정이 있습니다. 영업시간 안에서 선택해 주세요."),
	INVALID_RADIUS(HttpStatus.BAD_REQUEST, "ESTIMATE_INVALID_RADIUS400", "검색 반경은 0.5km, 1km, 1.5km 중에서 선택해 주세요."),
	SELECTED_SHOP_NOT_AVAILABLE(HttpStatus.CONFLICT, "ESTIMATE_SELECTED_SHOP_NOT_AVAILABLE409",
		"선택한 샵 중 반경 밖이거나 지금 견적을 받을 수 없는 샵이 있습니다. 샵 목록을 새로 불러와 주세요."),
	SELECTED_SHOP_CLOSED(HttpStatus.BAD_REQUEST, "ESTIMATE_SELECTED_SHOP_CLOSED400",
		"선택한 샵 중 희망 일정 모두 휴무이거나 영업시간 밖인 샵이 있습니다. 샵이나 일정을 바꿔 주세요.");

	private final HttpStatus status;
	private final String code;
	private final String message;
}
