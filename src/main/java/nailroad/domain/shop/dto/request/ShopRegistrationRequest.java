package nailroad.domain.shop.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties({"latitude", "longitude"})
public record ShopRegistrationRequest(
	@Schema(description = "샵 이름 (최대 30자)", example = "민서네일")
	@NotBlank @Size(max = 30) String shopName,
	@JsonProperty("shop_owner_phone")
	@Schema(description = "사장님 개인 휴대폰 번호")
	@NotBlank @Pattern(regexp = "010-?[0-9]{4}-?[0-9]{4}") String shopOwnerPhone,
	@Schema(description = "고객에게 공개할 매장 전화번호", example = "0507-1234-5678")
	@NotBlank @Pattern(regexp = ShopRegistrationRequest.SHOP_PHONE_PATTERN) String shopPhone,
	@Schema(description = "정산 계좌 은행명", example = "국민은행")
	@NotBlank @Size(max = 50) String bankName,
	@Schema(description = "정산 계좌번호. 숫자만 입력합니다.", example = "12345678901234")
	@NotBlank @Pattern(regexp = "[0-9]{1,20}") String accountNumber,
	@Schema(description = "정산 계좌 예금주 (최대 30자)", example = "김민서")
	@NotBlank @Size(max = 30) String accountHolder,
	@NotBlank @Size(max = 255) String shopAddress,
	@Size(max = 255) String detailAddress
) {
	static final String SHOP_PHONE_PATTERN =
		"(?:(?:02|0[3-6][0-9]|050[0-9])-?[0-9]{3,4}|070-?[0-9]{4}|14|1[568][0-9]{2})-?[0-9]{4}";
}
