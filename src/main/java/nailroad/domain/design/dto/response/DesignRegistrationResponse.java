package nailroad.domain.design.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record DesignRegistrationResponse(
	Long designId,
	Long shopId,
	String name,
	String designImageUrl,
	Integer imageWidth,
	Integer imageHeight,
	@Schema(description = "AI가 고른 스타일") List<FilterItem> styles,
	@Schema(description = "AI가 고른 쉐입") List<FilterItem> shapes,
	@Schema(description = "AI가 고른 메인 컬러 1개") List<FilterItem> colors,
	@Schema(description = "AI가 고른 해시태그") List<FilterItem> hashtags
) {

	public record FilterItem(
		@Schema(example = "ONE_TONE") String code,
		@Schema(example = "원톤") String label
	) {
	}
}
