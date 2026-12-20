package nailroad.domain.event.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
import nailroad.domain.event.service.EventService;
import nailroad.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/events")
@Tag(name = "Event", description = "이벤트 API")
public class EventController {

	private final EventService eventService;

	@GetMapping
	@Operation(summary = "홈 배너 목록 조회", description = """
		홈 상단에 보여줄 배너를 노출 순서대로 조회합니다. 비로그인 조회가 가능합니다.
		공개 상태이면서 오늘이 노출 기간 안에 있는 배너만 내려주며, 없으면 빈 목록입니다.
		""")
	public ApiResponse<List<Banner>> getBanners() {
		return ApiResponse.onSuccess("배너 목록을 조회했습니다.", eventService.getBanners());
	}
}
