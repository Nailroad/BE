package nailroad.domain.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.EventCreateRequest;
import nailroad.domain.admin.dto.request.EventUpdateRequest;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.EventCreateResponse;
import nailroad.domain.admin.service.AdminEventService;
import nailroad.global.response.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/events")
@Tag(name = "Admin Content", description = "관리자 콘텐츠 탭 API (관리자 토큰으로만 사용할 수 있습니다)")
public class AdminEventController {

	private final AdminEventService adminEventService;

	@GetMapping
	@Operation(summary = "홈 배너 목록 조회", description = """
		홈 상단 배너를 노출 순서대로 조회합니다. 순서가 같으면 최근에 등록한 배너가 먼저입니다.
		페이지를 나누지 않으며, 노출 기간이 지난 배너도 함께 내려줍니다.
		""")
	public ApiResponse<ListResponse> getList(
		@Parameter(description = "공개(true) 또는 숨김(false)만 조회합니다. 비우면 전체를 조회합니다.")
		@RequestParam(required = false) Boolean visible
	) {
		return ApiResponse.onSuccess("배너 목록을 조회했습니다.", adminEventService.getList(visible));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "홈 배너 등록",
		description = "이미지는 이미지 업로드 URL 발급 API(purpose=EVENT)로 먼저 올리고, 받은 imageKey를 보냅니다.")
	public ApiResponse<EventCreateResponse> create(@Valid @RequestBody EventCreateRequest request) {
		return ApiResponse.onCreated(adminEventService.create(request));
	}

	@PatchMapping("/{eventId}")
	@Operation(summary = "홈 배너 수정", description = "바꿀 항목만 보냅니다. 보내지 않은 항목은 기존 값을 유지합니다.")
	public ApiResponse<Void> update(@PathVariable Long eventId, @Valid @RequestBody EventUpdateRequest request) {
		adminEventService.update(eventId, request);
		return ApiResponse.onSuccess("배너를 수정했습니다.");
	}

	@DeleteMapping("/{eventId}")
	@Operation(summary = "홈 배너 삭제", description = "되돌릴 수 없습니다. 잠시 내리려면 숨김으로 수정합니다.")
	public ApiResponse<Void> delete(@PathVariable Long eventId) {
		adminEventService.delete(eventId);
		return ApiResponse.onSuccess("배너를 삭제했습니다.");
	}
}
