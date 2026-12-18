package nailroad.domain.shop.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse.RatingCount;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShopReviewQueryService {

	private final ShopRepository shopRepository;
	private final ShopReviewRepository shopReviewRepository;

	/**
	 * 공개된 샵의 리뷰 수, 평균 별점, 별점별 리뷰 수를 조회한다.
	 * 별점별 리뷰 수는 리뷰가 없는 별점도 0으로 채워 5점부터 1점까지 내려준다.
	 */
	public ReviewSummaryResponse getSummary(Long shopId) {
		if (shopId < 1) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		shopRepository.findPublicShop(shopId).orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));

		long[] countsByRating = new long[ShopReview.MAX_RATING + 1];
		long totalCount = 0;
		BigDecimal ratingSum = BigDecimal.ZERO;
		for (ShopReviewRepository.RatingCount row : shopReviewRepository.countByRating(shopId)) {
			countsByRating[toStar(row.getRating())] += row.getReviewCount();
			totalCount += row.getReviewCount();
			ratingSum = ratingSum.add(toDecimal(row.getRating()).multiply(BigDecimal.valueOf(row.getReviewCount())));
		}

		List<RatingCount> ratingCounts = new ArrayList<>();
		for (int rating = ShopReview.MAX_RATING; rating >= ShopReview.MIN_RATING; rating--) {
			ratingCounts.add(new RatingCount(rating, countsByRating[rating]));
		}
		return new ReviewSummaryResponse(totalCount, average(ratingSum, totalCount), ratingCounts);
	}

	/** 별점을 1~5 정수 칸에 넣는다. 지금은 정수만 받지만, 예전에 소수로 저장된 별점이 있으면 반올림한다. */
	private static int toStar(float rating) {
		return Math.clamp(Math.round(rating), ShopReview.MIN_RATING, ShopReview.MAX_RATING);
	}

	/**
	 * 저장된 별점(float)을 십진수로 바꾼다. 4.1f는 실제로 4.0999999…로 저장되어 그대로 더하면 반올림이 어긋나므로,
	 * Float.toString으로 의도한 값("4.1")을 꺼내 계산한다.
	 */
	private static BigDecimal toDecimal(float rating) {
		return new BigDecimal(Float.toString(rating));
	}

	private static double average(BigDecimal ratingSum, long totalCount) {
		if (totalCount == 0) {
			return 0.0;
		}
		return ratingSum.divide(BigDecimal.valueOf(totalCount), 1, RoundingMode.HALF_UP).doubleValue();
	}
}
