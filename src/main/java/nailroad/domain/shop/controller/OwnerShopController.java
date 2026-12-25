package nailroad.domain.shop.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.shop.dto.response.OwnerShopResponse;
import nailroad.domain.shop.service.OwnerShopService;
import nailroad.domain.user.entity.User;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/owner/shop")
@Tag(name = "Owner", description = "사장님 API (사장님 계정만 사용할 수 있습니다)")
public class OwnerShopController {

	private final OwnerShopService ownerShopService;

	@GetMapping
	@Operation(summary = "내 샵 조회", description = """
		사장님 마이 화면에 보여줄 내 샵의 입점 심사 상태, 신청 정보, 샵 정보 등록을 끝낸 단계 수, 디자이너와 사진을 조회합니다.
		""")
	public ApiResponse<OwnerShopResponse> getMyShop(@Parameter(hidden = true) @AuthenticationPrincipal User user) {
		return ApiResponse.onSuccess("내 샵을 조회했습니다.", ownerShopService.getMyShop(user.getId()));
	}
}
