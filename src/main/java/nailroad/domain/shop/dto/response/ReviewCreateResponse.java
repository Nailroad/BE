package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReviewCreateResponse")
public record ReviewCreateResponse(
	@Schema(description = "등록한 리뷰 ID", example = "41") Long reviewId
) {
}
