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
	@Operation(summary = "견적 요청 등록 (지정샵 / 여러 샵)", description = """
		designId(디자인 상세) 또는 imageKey(직접 업로드) 중 하나를 보냅니다. 희망 일정은 내일부터 14일 후까지, 1시간 단위입니다.
		SINGLE은 shopId가 필요하고, 모든 일정이 샵 영업시간 안에 있어야 합니다.
		REGION은 latitude, longitude, radiusKm(1/3/5)가 필요하고, 반경 안에서 영업시간이 맞는 샵들에 보냅니다.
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
