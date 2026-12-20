package nailroad.domain.magazine.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class MagazineQueryResponse {

	private MagazineQueryResponse() {
	}

	@Schema(name = "MagazineListResponse")
	public record ListResponse(
		List<Item> items,
		int size,
		boolean hasNext,
		@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 매거진 ID") Long nextCursor
	) {
	}

	@Schema(name = "MagazineListItem")
	public record Item(
		Long magazineId,
		String title,
		@Schema(description = "대표 이미지 조회 URL") String imageUrl
	) {
	}
}
