package nailroad.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.request.DesignOrderRequest;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.dto.response.ShopDesignResponse;
import nailroad.domain.design.service.DesignRegistrationService;
import nailroad.domain.design.service.DesignService;
import nailroad.domain.design.service.ShopDesignService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shops/{shopId}/designs")
@RequiredArgsConstructor
@Tag(name = "Design", description = "디자인 검색 API")
public class ShopDesignController {

	private final DesignRegistrationService designRegistrationService;
	private final ShopDesignService shopDesignService;
	private final DesignService designService;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "디자인 등록", description = """
		승인된 샵의 소유자가 디자인을 등록합니다. 이미지는 DESIGN 용도로 업로드 URL을 발급받아 먼저 올립니다.
		AI가 이미지를 분류해 스타일·쉐입·컬러·해시태그를 붙이며, 몇 초 걸릴 수 있습니다.
		분류에 실패하면 디자인을 저장하지 않으므로 같은 이미지 키로 다시 요청하면 됩니다.
		""")
	public ApiResponse<DesignRegistrationResponse> register(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@Valid @RequestBody DesignRegistrationRequest request
	) {
		return ApiResponse.onCreated(designRegistrationService.register(requireUserId(user), shopId, request));
	}

	@GetMapping
	@Operation(summary = "샵 디자인 목록 조회", description = """
		공개된 샵의 디자인을 사장님이 정한 순서대로 모두 조회합니다. 숨긴 디자인은 빠집니다.
		로그인한 회원이면 isLiked에 좋아요 여부를, 아니면 false를 내려줍니다.""")
	public ApiResponse<List<DesignSearchResponse.Item>> getShopDesigns(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId
	) {
		return ApiResponse.onSuccess("샵 디자인 목록을 조회했습니다.",
			designService.getShopDesigns(user == null ? null : user.getId(), shopId));
	}

	@GetMapping("/manage")
	@Operation(summary = "내 샵 디자인 목록 조회", description = "샵 소유자가 본인 샵의 디자인을 노출 순서대로 모두 조회합니다.")
	public ApiResponse<List<ShopDesignResponse>> getDesigns(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId
	) {
		return ApiResponse.onSuccess("디자인 목록을 조회했습니다.",
			shopDesignService.getDesigns(requireUserId(user), shopId));
	}

	@DeleteMapping("/{designId}")
	@Operation(summary = "디자인 삭제", description = """
		샵 소유자가 본인 샵의 디자인을 삭제합니다. 삭제한 디자인은 목록·검색·상세·찜에서 보이지 않고,
		이미 받은 견적과 예약에는 그대로 남습니다.
		""")
	public ApiResponse<Void> delete(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@PathVariable Long designId
	) {
		shopDesignService.delete(requireUserId(user), shopId, designId);
		return ApiResponse.onSuccess("디자인을 삭제했습니다.");
	}

	@PutMapping("/order")
	@Operation(summary = "디자인 순서 변경", description = """
		샵 소유자가 본인 샵 디자인의 노출 순서를 바꿉니다. 샵의 모든 디자인 ID를 원하는 순서대로 보냅니다.
		빠지거나 중복된 ID가 있으면 400을 반환하므로, 목록을 다시 조회한 뒤 요청하면 됩니다.
		""")
	public ApiResponse<Void> changeOrder(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@PathVariable Long shopId,
		@Valid @RequestBody DesignOrderRequest request
	) {
		shopDesignService.changeOrder(requireUserId(user), shopId, request.designIds());
		return ApiResponse.onSuccess("디자인 순서를 변경했습니다.");
	}

	private static Long requireUserId(User user) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return user.getId();
	}
}
