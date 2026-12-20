package nailroad.domain.magazine.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Detail;
import nailroad.domain.magazine.dto.MagazineQueryResponse.ListResponse;
import nailroad.domain.magazine.service.MagazineService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/magazines")
@Tag(name = "Magazine", description = "매거진 API")
public class MagazineController {

	private final MagazineService magazineService;

	@GetMapping
	@Operation(summary = "매거진 목록 조회", description = """
		공개된 매거진을 최신순으로 조회합니다. 비로그인 조회가 가능합니다.
		첫 페이지는 cursor 없이 요청하고, 다음 페이지는 이전 응답의 nextCursor를 cursor로 보냅니다.
		홈의 매거진 영역에서는 size를 작게 보내 사용합니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(description = "이전 응답의 nextCursor에 담긴 마지막 매거진 ID") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 매거진 수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("매거진 목록을 조회했습니다.", magazineService.getList(cursor, size));
	}

	@GetMapping("/{magazineId}")
	@Operation(summary = "매거진 상세 조회",
		description = "비로그인 조회가 가능합니다. 없는 매거진이거나 숨긴 매거진이면 404를 반환합니다.")
	public ApiResponse<Detail> getDetail(@PathVariable Long magazineId) {
		return ApiResponse.onSuccess("매거진을 조회했습니다.", magazineService.getDetail(magazineId));
	}
}
