package nailroad.domain.design.dto.response;

public record ShopDesignResponse(
	Long designId,
	String name,
	String designImageUrl,
	Integer imageWidth,
	Integer imageHeight
) {
}
