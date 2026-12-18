package nailroad.domain.shop.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import nailroad.domain.shop.entity.ShopReview;

@Schema(name = "ReviewCreateRequest")
public record ReviewCreateRequest(
	@Schema(description = "만족도 (별점 1~5)", example = "5")
	@NotNull @Min(ShopReview.MIN_RATING) @Max(ShopReview.MAX_RATING) Integer rating,

	@Schema(description = "상세 후기 (최대 100자)", example = "원하던 핑크 시럽네일로 너무 예쁘게 완성됐어요!")
	@NotBlank @Size(max = ShopReview.MAX_CONTENT_LENGTH) String content,

	@Schema(description = "REVIEW 용도로 발급받은 이미지 키 (최대 5장, 화면에 보일 순서)")
	@Size(max = ShopReview.MAX_IMAGES) List<@NotBlank String> imageKeys
) {
}
