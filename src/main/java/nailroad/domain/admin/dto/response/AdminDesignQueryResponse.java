package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import nailroad.domain.design.dto.response.FilterItem;

public final class AdminDesignQueryResponse {

	private AdminDesignQueryResponse() {
	}

	@Schema(name = "AdminDesignList")
	public record ListResponse(
		@Schema(description = "등록된 디자인 수. 숨긴 디자인도 포함합니다.") int totalCount,
		@Schema(description = "샵에서 정한 노출 순서") List<Item> designs
	) {
	}

	@Schema(name = "AdminDesignItem")
	public record Item(
		Long designId,
		@Schema(description = "디자인 이름. 없으면 null입니다.") String name,
		String designImageUrl,
		Integer imageWidth,
		Integer imageHeight,
		@Schema(description = "공개 여부") boolean visible
	) {
	}

	@Schema(name = "AdminDesignReviewList")
	public record ReviewListResponse(
		@Schema(description = "검수 대기 디자인 수") long pendingCount,
		@Schema(description = "검수 완료 디자인 수") long reviewedCount,
		List<ReviewItem> items,
		int size,
		boolean hasNext,
		Long nextCursor
	) {
	}

	@Schema(name = "AdminDesignReviewItem", description = "노출이 꺼진 태그도 포함합니다.")
	public record ReviewItem(
		Long designId,
		String shopName,
		String designImageUrl,
		Integer imageWidth,
		Integer imageHeight,
		List<FilterItem> styles,
		List<FilterItem> shapes,
		List<FilterItem> colors,
		List<FilterItem> hashtags
	) {
	}
}
