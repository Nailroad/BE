package nailroad.domain.design.code;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import nailroad.global.code.BaseErrorCode;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum DesignErrorCode implements BaseErrorCode {
    INVALID_FILTER(HttpStatus.BAD_REQUEST, "DESIGN_INVALID_FILTER400", "지원하지 않는 디자인 필터 값입니다."),
    INVALID_CURSOR(HttpStatus.BAD_REQUEST, "INVALID_CURSOR400", "올바르지 않은 커서입니다."),
    INVALID_PAGE_SIZE(HttpStatus.BAD_REQUEST, "INVALID_PAGE_SIZE400", "조회 개수는 1 이상 50 이하의 정수여야 합니다."),
    INVALID_DESIGN_ID(HttpStatus.BAD_REQUEST, "DESIGN_INVALID_ID400", "올바르지 않은 디자인 ID입니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "DESIGN_UNAUTHORIZED401", "인증이 필요합니다."),
    DESIGN_NOT_FOUND(HttpStatus.NOT_FOUND, "DESIGN_NOT_FOUND404", "디자인을 찾을 수 없습니다."),
    NOT_SHOP_OWNER(HttpStatus.FORBIDDEN, "DESIGN_NOT_SHOP_OWNER403", "샵 소유자만 디자인을 관리할 수 있습니다."),
    SHOP_NOT_APPROVED(HttpStatus.CONFLICT, "DESIGN_SHOP_NOT_APPROVED409", "승인된 샵만 디자인을 등록할 수 있습니다."),
    INVALID_ORDER(HttpStatus.BAD_REQUEST, "DESIGN_INVALID_ORDER400",
        "샵에 등록된 모든 디자인을 한 번씩 순서대로 보내야 합니다."),
    INVALID_IMAGE_KEY(HttpStatus.BAD_REQUEST, "DESIGN_INVALID_IMAGE_KEY400", "이 샵에 등록할 수 없는 이미지 키입니다."),
    IMAGE_NOT_FOUND(HttpStatus.BAD_REQUEST, "DESIGN_IMAGE_NOT_FOUND400", "업로드한 디자인 이미지를 찾을 수 없습니다."),
    INVALID_IMAGE(HttpStatus.BAD_REQUEST, "DESIGN_INVALID_IMAGE400", "디자인 이미지를 읽을 수 없습니다."),
    CLASSIFICATION_FAILED(HttpStatus.BAD_GATEWAY, "DESIGN_CLASSIFICATION_FAILED502",
        "디자인을 분류하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    CLASSIFIER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "DESIGN_CLASSIFIER_UNAVAILABLE503",
        "디자인 분류를 지금 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
