package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

public final class AdminMagazineQueryResponse {

	private AdminMagazineQueryResponse() {
	}

	@Schema(name = "AdminMagazineList")
	public record ListResponse(
		@Schema(description = "전체 매거진 수") int totalCount,
		@Schema(description = "최신순") List<Item> magazines
	) {
	}

	@Schema(name = "AdminMagazineItem")
	public record Item(
		Long magazineId,
		String title,
		String content,
		@Schema(description = "보여줄 순서. 첫 번째가 대표 이미지입니다.") List<Image> images,
		@Schema(description = "공개 여부") boolean visible,
		@Schema(description = "등록 시각") LocalDateTime createdAt
	) {
	}

	@Schema(name = "AdminMagazineImage")
	public record Image(
		@Schema(description = "수정할 때 남겨 둘 이미지로 다시 보내는 키") String imageKey,
		@Schema(description = "이미지 조회 URL") String imageUrl
	) {
	}
}
