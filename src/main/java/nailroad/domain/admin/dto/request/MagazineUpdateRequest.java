package nailroad.domain.admin.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import nailroad.domain.magazine.entity.Magazine;

/** 바꿀 항목만 보낸다. 보내지 않은 항목은 기존 값을 유지한다. */
public record MagazineUpdateRequest(
	@Schema(description = "제목 (최대 100자)", example = "말랑말랑 피치코어")
	@Size(max = 100) @Pattern(regexp = EventUpdateRequest.NOT_BLANK_PATTERN, message = "제목을 입력해 주세요.") String title,
	@Schema(description = "본문 (최대 2000자)", example = "손끝에 복숭아 한 입")
	@Size(max = 2000) @Pattern(regexp = EventUpdateRequest.NOT_BLANK_PATTERN, message = "본문을 입력해 주세요.") String content,
	@Schema(description = "이미지를 바꿀 때 보내는 전체 imageKey 목록 (1~10장). 남겨 둘 이미지의 키도 함께 보내며, 첫 번째가 대표 이미지입니다.",
		example = "[\"magazines/0b7a1f4e-3c52-4d8a-9f0e-6a1b2c3d4e5f.jpg\"]")
	@Size(min = 1, max = Magazine.MAX_IMAGES)
	List<@NotNull @Pattern(regexp = MagazineCreateRequest.IMAGE_KEY_PATTERN) String> imageKeys,
	@Schema(description = "공개 여부. false면 고객에게 보이지 않습니다.", example = "false") Boolean visible
) {

	@JsonIgnore
	@AssertTrue(message = "수정할 매거진 정보를 한 항목 이상 입력해 주세요.")
	public boolean isUpdateRequested() {
		return title != null || content != null || imageKeys != null || visible != null;
	}
}
