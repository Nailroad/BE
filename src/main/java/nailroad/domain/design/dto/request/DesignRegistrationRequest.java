package nailroad.domain.design.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record DesignRegistrationRequest(
	@Schema(description = """
		디자인 이름(선택). 보내지 않거나 비워서 보내면 이름 없이 저장하고, 조회할 때 name은 null입니다.
		AI 분류에서 웨딩·졸업 같은 용도를 판단할 때도 참고합니다.
		""", example = "밀키 누드 로즈 웨딩 네일")
	@Size(max = 255) String name,
	@Schema(description = "DESIGN 용도로 발급받아 업로드한 이미지 키 (designs/{shopId}/...)",
		example = "designs/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg")
	@NotBlank @Size(max = 1024) String imageKey,
	@Schema(description = "원본 이미지 가로 크기(px)", example = "1080") @NotNull @Positive Integer imageWidth,
	@Schema(description = "원본 이미지 세로 크기(px)", example = "1350") @NotNull @Positive Integer imageHeight
) {
}
