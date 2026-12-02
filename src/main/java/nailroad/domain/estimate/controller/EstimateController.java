package nailroad.domain.estimate.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.estimate.dto.EstimateCreateRequest;
import nailroad.domain.estimate.dto.EstimateCreateResponse;
import nailroad.domain.estimate.service.EstimateService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/estimates")
@RequiredArgsConstructor
@Tag(name = "Estimate", description = "견적 요청 API")
public class EstimateController {

	private final EstimateService estimateService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "견적 요청 등록 (지정샵)", description = """
		디자인 상세에서 요청하면 designId를, 매칭(직접 업로드)으로 요청하면 ESTIMATE 용도로 발급받은 imageKey를 보냅니다.
		지정샵(SINGLE)은 shopId가 필요합니다. 희망 일정은 내일 이후 날짜만 가능하며, 시간 지정은 1시간 단위입니다.
		지정샵은 모든 일정이 샵 영업시간(GET /api/v1/shops/{shopId}의 businessHours) 안에 있어야 합니다.
		""")
	public ApiResponse<EstimateCreateResponse> create(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Valid @RequestBody EstimateCreateRequest request
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return ApiResponse.onCreated(estimateService.create(user.getId(), request));
	}
}
