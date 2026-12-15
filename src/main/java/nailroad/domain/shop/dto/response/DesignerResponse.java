package nailroad.domain.shop.dto.response;

import java.util.List;

public record DesignerResponse(
	Long designerId,
	String name,
	String profileImageUrl,
	String description,
	List<String> specialties
) {
}
