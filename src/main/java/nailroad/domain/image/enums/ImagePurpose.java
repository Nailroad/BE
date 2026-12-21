package nailroad.domain.image.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ImagePurpose {

    SHOP("shops"),
    DESIGN("designs"),
    REVIEW("reviews"),
    DESIGNER("designers"),
    /** 매칭(직접 업로드) 견적 요청 이미지. 키는 estimates/{userId}/... 로 발급한다. */
    ESTIMATE("estimates"),
    /** 홈 배너와 매거진 이미지. 관리자만 올린다. */
    EVENT("events"),
    MAGAZINE("magazines"),
    ;

    /** 업로드 URL을 발급할 때 만드는 파일 이름: {UUID}.{확장자} */
    public static final String FILE_NAME_PATTERN = "[0-9a-f-]{36}\\.(jpg|png|webp|heic|heif)";

    private final String keyPrefix;

    public boolean isAdminOnly() {
        return this == EVENT || this == MAGAZINE;
    }
}
