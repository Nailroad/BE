package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.ShopRejectRequest;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.Detail;
import nailroad.domain.admin.dto.response.AdminShopQueryResponse.ListResponse;
import nailroad.domain.admin.service.AdminShopService;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.service.ShopDeletionService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/shops")
@Tag(name = "Admin Shop Approval", description = "관리자 샵 승인 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminShopController {

	private final AdminShopService adminShopService;
	private final ShopDeletionService shopDeletionService;

	@GetMapping
	@Operation(summary = "입점 신청 목록 조회", description = """
		샵 입점 신청을 최근 신청순으로 조회합니다. 페이지를 나누지 않고 전체를 내려줍니다.
		approvalStatus를 비우면 전체, PENDING(승인 대기), APPROVED(승인 완료), REJECTED(반려)로 거릅니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(description = "승인 상태. 비우면 전체를 조회합니다.") @RequestParam(required = false)
		ShopApprovalStatus approvalStatus
	) {
		return ApiResponse.onSuccess("입점 신청 목록을 조회했습니다.", adminShopService.getList(approvalStatus));
	}

	@GetMapping("/{shopId}")
	@Operation(summary = "입점 신청 상세 조회", description = "사장님 연락처와 정산 계좌, 신청 시각까지 조회합니다.")
	public ApiResponse<Detail> getDetail(@PathVariable Long shopId) {
		return ApiResponse.onSuccess("입점 신청을 조회했습니다.", adminShopService.getDetail(shopId));
	}

	@PatchMapping("/{shopId}/approve")
	@Operation(summary = "입점 신청 승인", description = "승인 대기 중인 신청만 승인할 수 있습니다. 아니면 409를 반환합니다.")
	public ApiResponse<Void> approve(@PathVariable Long shopId) {
		adminShopService.approve(shopId);
		return ApiResponse.onSuccess("입점 신청을 승인했습니다.");
	}

	@PatchMapping("/{shopId}/reject")
	@Operation(summary = "입점 신청 반려", description = """
		승인 대기 중인 신청만 반려할 수 있습니다. 아니면 409를 반환합니다.
		반려 사유는 선택(최대 100자)이며, 요청 본문 없이 보내도 됩니다.
		""")
	public ApiResponse<Void> reject(
		@PathVariable Long shopId,
		@Valid @RequestBody(required = false) ShopRejectRequest request
	) {
		adminShopService.reject(shopId, request == null ? null : request.reason());
		return ApiResponse.onSuccess("입점 신청을 반려했습니다.");
	}

	@DeleteMapping("/{shopId}")
	@Operation(summary = "샵 삭제", description = """
		심사 상태와 관계없이 삭제합니다. 삭제하면 되돌릴 수 없습니다.
		진행 중인 예약이 있으면 409를 반환하므로, 예약을 먼저 취소해야 합니다. 진행 중인 견적은 함께 종료됩니다.
		""")
	public ApiResponse<Void> delete(@PathVariable Long shopId) {
		shopDeletionService.deleteByAdmin(shopId);
		return ApiResponse.onSuccess("샵을 삭제했습니다.");
	}
}
