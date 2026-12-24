package nailroad.domain.design.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 디자인에 붙은 필터 항목. 화면에는 label을 보여주고, 검색할 때는 code를 보낸다. */
public record FilterItem(
	@Schema(example = "ONE_TONE") String code,
	@Schema(example = "원톤") String label
) {
}
