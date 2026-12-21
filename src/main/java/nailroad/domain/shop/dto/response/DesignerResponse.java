package nailroad.domain.shop.dto.response;

import java.util.List;
import nailroad.domain.shop.entity.Designer;

public record DesignerResponse(
	Long designerId,
	String name,
	String profileImageUrl,
	String description,
	List<String> specialties
) {

	public static DesignerResponse from(Designer designer) {
		return new DesignerResponse(designer.getId(), designer.getName(), designer.getProfileImageUrl(),
			designer.getDescription(), designer.getSpecialties());
	}
}
