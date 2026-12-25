package nailroad.domain.shop.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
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
	@Schema(description = "정산 계좌 예금주") String accountHolder,
	@Schema(description = """
		샵 정보 등록에서 앞에서부터 연속으로 끝낸 단계 수 (0~4). 단계 순서는 기본 정보, 가격, 디자인, 디자이너입니다.
		예를 들어 2면 "2/4"로 보여주고, 이어서 3번째 단계(디자인)를 등록하면 됩니다. 4면 등록이 끝난 상태입니다.
		""") int completedSteps,
	@Schema(description = "디자이너 목록 (등록순)") List<DesignerResponse> designers,
	@Schema(description = "샵 사진 목록 (저장된 순서). 사진이 없으면 빈 배열입니다.") List<Image> images
) {

	@Schema(name = "OwnerShopImage")
	public record Image(
		@Schema(description = "샵 정보를 수정할 때 남길 사진으로 다시 보내는 키") String imageKey,
		@Schema(description = "사진 조회 URL") String imageUrl
	) {
	}
}
