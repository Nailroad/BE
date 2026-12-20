package nailroad.domain.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.magazine.entity.Magazine;

public record MagazineCreateRequest(
	@Schema(description = "제목 (최대 100자)", example = "말랑말랑 피치코어")
	@NotBlank @Size(max = 100) String title,
	@Schema(description = "본문 (최대 2000자)", example = "손끝에 복숭아 한 입")
	@NotBlank @Size(max = 2000) String content,
	@Schema(description = "이미지 업로드 URL 발급(purpose=MAGAZINE) 응답의 imageKey 목록. 보여줄 순서대로 1~10장이며 첫 번째가 대표 이미지입니다.",
		example = "[\"magazines/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg\"]")
	@NotEmpty @Size(max = Magazine.MAX_IMAGES) List<@NotNull @Pattern(regexp = IMAGE_KEY_PATTERN) String> imageKeys
) {

	static final String IMAGE_KEY_PATTERN = "magazines/" + ImagePurpose.FILE_NAME_PATTERN;
}
