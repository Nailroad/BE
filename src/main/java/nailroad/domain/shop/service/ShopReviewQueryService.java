package nailroad.domain.shop.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.dto.response.ReviewListResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse.RatingCount;
import nailroad.domain.shop.entity.ShopReview;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.shop.repository.ShopReviewRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShopReviewQueryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;
	/** 익명 닉네임에 쓰는 동물. 순서를 바꾸면 기존 회원의 닉네임이 바뀌므로 뒤에만 추가한다. */
	private static final List<String> ANONYMOUS_ANIMALS = List.of(
		"사자", "호랑이", "토끼", "고양이", "강아지", "여우", "곰", "판다", "다람쥐", "펭귄", "코알라", "수달");

	private final ShopRepository shopRepository;
	private final ShopReviewRepository shopReviewRepository;
	private final CloudFrontImageUrlService imageUrlService;

	/**
	 * 공개된 샵의 리뷰 수, 평균 별점, 별점별 리뷰 수를 조회한다.
	 * 별점별 리뷰 수는 리뷰가 없는 별점도 0으로 채워 5점부터 1점까지 내려준다.
	 */
	public ReviewSummaryResponse getSummary(Long shopId) {
		validatePublicShop(shopId);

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

	/** 공개된 샵의 리뷰를 최신순으로 한 페이지 조회한다. 리뷰가 없으면 빈 목록을 돌려준다. */
	public ReviewListResponse getList(Long shopId, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		validatePublicShop(shopId);

		long maxExclusiveId = Objects.requireNonNullElse(cursor, Long.MAX_VALUE);
		Slice<ShopReview> page = shopReviewRepository.findPage(shopId, maxExclusiveId, PageRequest.ofSize(pageSize));
		List<ReviewListResponse.Item> items = page.stream().map(this::toItem).toList();
		Long nextCursor = page.hasNext() ? items.getLast().reviewId() : null;
		return new ReviewListResponse(items, pageSize, page.hasNext(), nextCursor);
	}

	private void validatePublicShop(Long shopId) {
		if (shopId < 1) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		shopRepository.findPublicShop(shopId).orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
	}

	private ReviewListResponse.Item toItem(ShopReview review) {
		List<String> imageUrls = review.getReviewImages().stream().map(imageUrlService::readUrl).toList();
		return new ReviewListResponse.Item(review.getId(), anonymousNickname(review.getUser().getId()),
			toStar(review.getRating()), review.getContent(), imageUrls, review.getCreatedAt());
	}

	/** 실명 대신 회원 ID로 고른 동물로 "익명의 사자" 같은 닉네임을 만든다. 같은 회원은 항상 같은 닉네임이다. */
	static String anonymousNickname(Long userId) {
		return "익명의 " + ANONYMOUS_ANIMALS.get((int) Math.floorMod(userId, (long) ANONYMOUS_ANIMALS.size()));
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
