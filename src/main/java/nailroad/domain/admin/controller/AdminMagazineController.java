package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.MagazineCreateRequest;
import nailroad.domain.admin.dto.request.MagazineUpdateRequest;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.MagazineCreateResponse;
import nailroad.domain.admin.service.AdminMagazineService;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/magazines")
@Tag(name = "Admin Content", description = "관리자 콘텐츠 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminMagazineController {

	private final AdminMagazineService adminMagazineService;

	@GetMapping
	@Operation(summary = "매거진 목록 조회", description = "숨긴 매거진까지 최신순으로 모두 조회합니다. 페이지를 나누지 않습니다.")
	public ApiResponse<ListResponse> getList() {
		return ApiResponse.onSuccess("매거진 목록을 조회했습니다.", adminMagazineService.getList());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "매거진 등록", description = """
		등록하면 바로 공개됩니다.
		이미지는 이미지 업로드 URL 발급 API(purpose=MAGAZINE)로 먼저 올리고, 받은 imageKey를 보냅니다.
		""")
	public ApiResponse<MagazineCreateResponse> create(@Valid @RequestBody MagazineCreateRequest request) {
		return ApiResponse.onCreated(adminMagazineService.create(request));
	}

	@PatchMapping("/{magazineId}")
	@Operation(summary = "매거진 수정",
		description = "바꿀 항목만 보냅니다. 보내지 않은 항목은 기존 값을 유지합니다. 숨기거나 다시 공개할 때는 visible만 보냅니다.")
	public ApiResponse<Void> update(@PathVariable Long magazineId, @Valid @RequestBody MagazineUpdateRequest request) {
		adminMagazineService.update(magazineId, request);
		return ApiResponse.onSuccess("매거진을 수정했습니다.");
	}

	@DeleteMapping("/{magazineId}")
	@Operation(summary = "매거진 삭제", description = "되돌릴 수 없습니다. 잠시 내리려면 숨김으로 수정합니다.")
	public ApiResponse<Void> delete(@PathVariable Long magazineId) {
		adminMagazineService.delete(magazineId);
		return ApiResponse.onSuccess("매거진을 삭제했습니다.");
	}
}
