package nailroad.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.service.DesignLikeService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/designs/{designId}/like")
@Tag(name = "Design Like", description = "디자인 좋아요 API")
public class DesignLikeController {

	private final DesignLikeService designLikeService;

	@PutMapping
	@Operation(summary = "디자인 좋아요", description = """
		승인된 샵의 디자인에 좋아요합니다. 이미 좋아요한 디자인이면 그대로 성공합니다.
		디자인이 없거나 샵이 승인 상태가 아니면 404를 응답합니다.""")
	public ApiResponse<Void> like(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long designId
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		designLikeService.like(user.getId(), designId);
		return ApiResponse.onSuccess("디자인에 좋아요했습니다.");
	}

	@DeleteMapping
	@Operation(summary = "디자인 좋아요 취소", description = "디자인 좋아요를 취소합니다. 좋아요하지 않은 디자인이어도 그대로 성공합니다.")
	public ApiResponse<Void> unlike(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long designId
	) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		designLikeService.unlike(user.getId(), designId);
		return ApiResponse.onSuccess("디자인 좋아요를 취소했습니다.");
	}
}
