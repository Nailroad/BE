package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import nailroad.domain.shop.enums.ShopApprovalStatus;

@Schema(name = "OwnerShopResponse")
public record OwnerShopResponse(
	Long shopId,
	String shopName,
	ShopApprovalStatus approvalStatus,
	@Schema(description = "반려 사유. 반려되지 않았거나 사유 없이 반려되었으면 null입니다.") String rejectReason,
	@Schema(description = "매장 전화번호") String shopPhone,
	@Schema(description = "사장님 개인 휴대폰 번호") String shopOwnerPhone,
	String shopAddress,
	String detailAddress,
	@Schema(description = "정산 계좌 은행명") String bankName,
	@Schema(description = "정산 계좌번호 (숫자만)") String accountNumber,
	@Schema(description = "정산 계좌 예금주") String accountHolder
) {
}
