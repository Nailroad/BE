package nailroad.domain.admin.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import nailroad.domain.shop.enums.ShopApprovalStatus;

public final class AdminShopQueryResponse {

	private AdminShopQueryResponse() {
	}

	@Schema(name = "AdminShopList")
	public record ListResponse(
		@Schema(description = "조회한 입점 신청 수") int totalCount,
		@Schema(description = "최근 신청순") List<Item> shops
	) {
	}

	@Schema(name = "AdminShopListItem")
	public record Item(
		Long shopId,
		String shopName,
		@Schema(description = "매장 전화번호") String shopPhone,
		String shopAddress,
		String detailAddress,
		ShopApprovalStatus approvalStatus,
		@Schema(description = "등록된 디자인 수. 숨긴 디자인도 포함합니다.") long designCount
	) {
	}

	@Schema(name = "AdminShopDetail")
	public record Detail(
		Long shopId,
		String shopName,
		@Schema(description = "매장 전화번호") String shopPhone,
		@Schema(description = "사장님 개인 휴대폰 번호") String shopOwnerPhone,
		String shopAddress,
		String detailAddress,
		@Schema(description = "사장님 정산 계좌 은행명") String bankName,
		@Schema(description = "사장님 정산 계좌번호 (숫자만)") String accountNumber,
		@Schema(description = "사장님 정산 계좌 예금주") String accountHolder,
		ShopApprovalStatus approvalStatus,
		@Schema(description = "반려 사유. 반려하지 않았거나 사유 없이 반려했으면 null입니다.") String rejectReason,
		@Schema(description = "입점 신청 시각") LocalDateTime appliedAt
	) {
	}
}
