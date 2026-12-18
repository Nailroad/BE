package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(name = "ReviewSummaryResponse")
public record ReviewSummaryResponse(
	@Schema(description = "전체 리뷰 수", example = "357") long totalCount,
	@Schema(description = "평균 별점. 소수 첫째 자리에서 반올림하며, 리뷰가 없으면 0.0", example = "4.4")
	double averageRating,
	@Schema(description = "별점별 리뷰 수. 5점부터 1점까지 항상 5개") List<RatingCount> ratingCounts
) {

	@Schema(name = "ReviewRatingCount")
	public record RatingCount(
		@Schema(description = "별점", example = "5") int rating,
		@Schema(description = "이 별점을 준 리뷰 수", example = "24") long count
	) {
	}
}
