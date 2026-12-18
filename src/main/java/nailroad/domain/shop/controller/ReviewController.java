package nailroad.domain.shop.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.shop.dto.request.ReviewCreateRequest;
import nailroad.domain.shop.dto.response.ReviewCreateResponse;
import nailroad.domain.shop.dto.response.ReviewListResponse;
import nailroad.domain.shop.dto.response.ReviewSummaryResponse;
import nailroad.domain.shop.service.ShopReviewQueryService;
import nailroad.domain.shop.service.ShopReviewService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Review", description = "리뷰 API")
public class ReviewController {

	private final ShopReviewService shopReviewService;
	private final ShopReviewQueryService shopReviewQueryService;

	@PostMapping("/api/v1/reservations/{reservationId}/review")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "리뷰 작성", description = """
		시술이 끝난(COMPLETED) 내 예약에 리뷰를 씁니다. 예약 하나에 리뷰는 하나만 쓸 수 있습니다.
		만족도(별점 1~5)와 상세 후기(1~100자)는 필수이고, 사진은 최대 5장까지 첨부할 수 있습니다.
		사진은 이미지 업로드 URL 발급(purpose: REVIEW)으로 받은 imageKey를 올린 순서대로 보냅니다.
		내 예약이 아니면 404, 시술이 끝나지 않았거나 이미 리뷰를 쓴 예약이면 409를 반환합니다.
		""")
	public ApiResponse<ReviewCreateResponse> create(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long reservationId,
		@Valid @RequestBody ReviewCreateRequest request
	) {
		return ApiResponse.onCreated(shopReviewService.create(user.getId(), reservationId, request));
	}

	@GetMapping("/api/v1/shops/{shopId}/reviews/summary")
	@Operation(summary = "리뷰 요약 조회", description = """
		공개된 샵의 전체 리뷰 수, 평균 별점, 별점별 리뷰 수를 조회합니다. 비로그인 조회가 가능합니다.
		평균 별점은 소수 첫째 자리에서 반올림하고, 리뷰가 없으면 0.0입니다.
		별점별 리뷰 수는 5점부터 1점까지 항상 5개를 내려주며, 리뷰가 없는 별점은 0입니다.
		공개되지 않았거나 없는 샵이면 404를 반환합니다.
		""")
	public ApiResponse<ReviewSummaryResponse> getSummary(@PathVariable Long shopId) {
		return ApiResponse.onSuccess("리뷰 요약을 조회했습니다.", shopReviewQueryService.getSummary(shopId));
	}

	@GetMapping("/api/v1/shops/{shopId}/reviews")
	@Operation(summary = "리뷰 목록 조회", description = """
		공개된 샵의 리뷰를 최신순으로 조회합니다. 비로그인 조회가 가능합니다.
		첫 페이지는 cursor 없이 요청하고, 다음 페이지는 이전 응답의 nextCursor를 cursor로 보냅니다.
		작성자는 실명 대신 "익명의 사자" 같은 익명 닉네임으로 보여주며, 같은 회원은 항상 같은 닉네임입니다.
		리뷰가 없으면 빈 목록을 반환합니다. 공개되지 않았거나 없는 샵이면 404를 반환합니다.
		""")
	public ApiResponse<ReviewListResponse> getList(
		@PathVariable Long shopId,
		@Parameter(description = "이전 응답의 nextCursor에 담긴 마지막 리뷰 ID") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 리뷰 수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("리뷰 목록을 조회했습니다.", shopReviewQueryService.getList(shopId, cursor, size));
	}
}
