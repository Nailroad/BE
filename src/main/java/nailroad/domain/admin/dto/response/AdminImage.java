package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 관리자 수정 화면용 이미지. 이미지 목록을 통째로 바꾸는 수정 API에 남겨 둘 이미지의 키를 다시 보낼 수 있게 키와 URL을 함께 준다. */
@Schema(name = "AdminImage")
public record AdminImage(
	@Schema(description = "수정할 때 남겨 둘 이미지로 다시 보내는 키") String imageKey,
	@Schema(description = "이미지 조회 URL") String imageUrl
) {
}
