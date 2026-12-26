package nailroad.domain.design.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 디자인 검색 필터 화면에 보여줄 항목. 노출 중인 항목만 정렬 순서대로 담는다. */
public record DesignFilterListResponse(
	@Schema(description = "스타일") List<FilterItem> styles,
	@Schema(description = "쉐입") List<FilterItem> shapes,
	@Schema(description = "메인 컬러") List<FilterItem> colors,
	@Schema(description = "해시태그. 구분별로 묶는다.") List<HashtagGroupItem> hashtagGroups
) {

	public record HashtagGroupItem(
		@Schema(example = "MOOD") String group,
		@Schema(example = "분위기") String label,
		List<FilterItem> items
	) {
	}
}
