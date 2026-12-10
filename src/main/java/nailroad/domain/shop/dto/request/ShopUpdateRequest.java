package nailroad.domain.shop.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import nailroad.domain.shop.entity.Shop.DayHours;
import nailroad.domain.shop.entity.Shop.ShopEvent;
import nailroad.domain.shop.enums.ShopFacility;
import nailroad.domain.shop.enums.ShopStatus;

public record ShopUpdateRequest(
	@Pattern(regexp = ShopRegistrationRequest.SHOP_PHONE_PATTERN) String shopPhone,
	Map<DayOfWeek, @NotNull @Valid DayHours> businessHours,
	ShopStatus status,
	List<@NotNull ShopFacility> facilities,
	List<@NotNull @Size(max = 1024) @Pattern(regexp = "shops/[1-9][0-9]*/[A-Za-z0-9][A-Za-z0-9._-]*") String> imageKeys,
	@Schema(description = "매장 소개") @Size(max = 200) String introduction,
	@Schema(description = "이벤트 목록, 보내면 기존 목록을 통째로 교체") List<@NotNull @Valid ShopEvent> events,
	@Schema(description = "가격 정보 목록, 보내면 기존 목록을 통째로 교체") List<@NotNull @Valid Price> prices
) {
	@JsonIgnore
	@AssertTrue(message = "수정할 샵 정보를 한 항목 이상 입력해 주세요.")
	public boolean isUpdateRequested() {
		return shopPhone != null || businessHours != null || status != null || facilities != null
			|| imageKeys != null || introduction != null || events != null || prices != null;
	}

	@Schema(name = "ShopUpdatePriceRequest")
	public record Price(
		@NotBlank @Size(max = 255) String serviceName,
		@NotNull @PositiveOrZero Integer servicePrice
	) {
	}
}
