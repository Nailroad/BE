package nailroad.domain.user.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class MyLikeResponse {

	private MyLikeResponse() {
	}

	@Schema(name = "MyLikePage")
	public record LikePage<T>(
		@Schema(description = "최근에 찜한 순") List<T> items,
		int size,
		boolean hasNext,
		@Schema(description = "다음 페이지 요청에 cursor로 보낼 값(마지막 찜 ID). 마지막 페이지면 null입니다.") Long nextCursor,
		@Schema(description = "이 탭의 전체 찜 개수") long totalCount
	) {
	}

	@Schema(name = "MyDesignLikeItem")
	public record DesignItem(
		Long designId,
		String designImageUrl,
		@JsonProperty("image_width")
		@Schema(description = "디자인 등록 시 전달한 이미지 너비(px)",
			example = "1200", types = {"integer", "null"})
		Integer imageWidth,
		@JsonProperty("image_height")
		@Schema(description = "디자인 등록 시 전달한 이미지 높이(px)",
			example = "1600", types = {"integer", "null"})
		Integer imageHeight
	) {
	}

	@Schema(name = "MyShopLikeItem")
	public record ShopItem(
		Long shopId,
		String shopName,
		@Schema(description = "대표 이미지(첫 번째 샵 이미지) URL. 이미지가 없으면 null입니다.") String shopImageUrl,
		@Schema(description = "샵 주소. 화면에는 구까지만 잘라 보여줍니다.") String shopAddress
	) {
	}
}
