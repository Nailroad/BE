package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

@Schema(name = "ReviewListResponse")
public record ReviewListResponse(
	List<Item> items,
	int size,
	boolean hasNext,
	@Schema(description = "다음 페이지 요청의 cursor에 전달할 마지막 리뷰 ID") Long nextCursor
) {

	@Schema(name = "ReviewListItem")
	public record Item(
		@Schema(description = "리뷰 ID", example = "120") Long reviewId,
		@Schema(description = "작성자 익명 닉네임. 같은 회원은 항상 같은 닉네임입니다.", example = "익명의 사자") String nickname,
		@Schema(description = "별점 (1~5)", example = "5") int rating,
		@Schema(description = "상세 후기") String content,
		@Schema(description = "리뷰 사진 URL. 고객이 올린 순서이며, 사진이 없으면 빈 배열입니다.") List<String> imageUrls,
		@Schema(description = "작성 시각. 작성 시각을 기록하기 전의 기존 리뷰는 null입니다.") LocalDateTime createdAt
	) {
	}
}
