package nailroad.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.dto.DesignRecommendationResponse;
import nailroad.domain.design.dto.DesignSearchResponse;
import nailroad.domain.design.dto.response.DesignFilterListResponse;
import nailroad.domain.design.service.DesignService;
import nailroad.domain.user.entity.User;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Design", description = "디자인 검색 API")
public class DesignController {
    private final DesignService designService;

    @GetMapping("/api/v1/designs")
    @Operation(summary = "디자인 목록 조회", description = """
            디자인 이름 또는 붙어 있는 필터 항목 이름(예: 니트네일)으로 검색하고 필터를 적용합니다.
            style, shape, color, hashtag에는 필터 목록 API의 code를 보냅니다.
            같은 종류 안에서는 하나라도 맞으면, 종류끼리는 모두 맞아야 조회됩니다.
            없거나 노출이 꺼진 code를 보내면 400을 응답합니다.
            로그인한 회원이면 isLiked에 좋아요 여부를, 아니면 false를 내려줍니다.""")
    public ApiResponse<DesignSearchResponse> searchDesigns(
            @Parameter(hidden = true) @AuthenticationPrincipal User user,
            @RequestParam(required = false) String keyword,
            @Parameter(description = "스타일 code", example = "ONE_TONE")
            @RequestParam(required = false) List<String> style,
            @Parameter(description = "쉐입 code", example = "ROUND")
            @RequestParam(required = false) List<String> shape,
            @Parameter(description = "메인 컬러 code", example = "PINK")
            @RequestParam(required = false) List<String> color,
            @Parameter(description = "해시태그 code", example = "KNIT_NAIL")
            @RequestParam(required = false) List<String> hashtag,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") String size
    ) {
        return ApiResponse.onSuccess("디자인 목록을 조회했습니다.",
                designService.search(userId(user), keyword, style, shape, color, hashtag, cursor, size));
    }

    @GetMapping("/api/v1/designs/filters")
    @Operation(summary = "디자인 필터 목록 조회", description = """
            검색 필터 화면에 보여줄 스타일·쉐입·메인 컬러·해시태그를 정렬 순서대로 조회합니다.
            노출 중인 항목만 내려주며, 해시태그는 구분별로 묶습니다.""")
    public ApiResponse<DesignFilterListResponse> getFilters() {
        return ApiResponse.onSuccess("디자인 필터 목록을 조회했습니다.", designService.getFilters());
    }

    @GetMapping("/api/v1/designs/recommendations")
    @Operation(summary = "맞춤형 네일 목록 조회", description = """
            회원의 취향 해시태그와 겹치는 해시태그가 많은 디자인부터, 같으면 최신 디자인부터 조회합니다.
            로그인하지 않았거나 취향이 없거나 겹치는 디자인이 없으면 빈 목록을 응답합니다.""")
    public ApiResponse<DesignRecommendationResponse> getRecommendations(
            @Parameter(hidden = true) @AuthenticationPrincipal User user,
            @Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) String cursor,
            @Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 50)") @RequestParam(defaultValue = "20") String size
    ) {
        return ApiResponse.onSuccess("맞춤형 네일 목록을 조회했습니다.",
                designService.getRecommendations(userId(user), cursor, size));
    }

    @GetMapping("/api/v1/designs/{designId}")
    @Operation(summary = "디자인 상세 조회", description = """
            디자인의 스타일·쉐입·메인 컬러·해시태그와 좋아요 수를 함께 조회합니다.
            로그인한 회원이면 isLiked에 좋아요 여부를, 아니면 false를 내려줍니다.""")
    public ApiResponse<DesignDetailResponse> getDesign(
            @Parameter(hidden = true) @AuthenticationPrincipal User user,
            @PathVariable String designId
    ) {
        Long parsedDesignId;
        try {
            parsedDesignId = Long.parseLong(designId);
        } catch (NumberFormatException exception) {
            throw new CustomException(DesignErrorCode.INVALID_DESIGN_ID);
        }
        return ApiResponse.onSuccess("디자인 상세 정보를 조회했습니다.",
                designService.getDetail(userId(user), parsedDesignId));
    }

    @GetMapping("/api/v1/shops/{shopId}/designs")
    @Operation(summary = "샵 디자인 목록 조회", description = """
            공개된 샵의 디자인을 사장님이 정한 순서대로 모두 조회합니다. 숨긴 디자인은 빠집니다.
            로그인한 회원이면 isLiked에 좋아요 여부를, 아니면 false를 내려줍니다.""")
    public ApiResponse<List<DesignSearchResponse.Item>> getShopDesigns(
            @Parameter(hidden = true) @AuthenticationPrincipal User user,
            @PathVariable Long shopId
    ) {
        return ApiResponse.onSuccess("샵 디자인 목록을 조회했습니다.",
                designService.getShopDesigns(userId(user), shopId));
    }

    /** 로그인하지 않아도 조회할 수 있다. 로그인한 회원이면 좋아요 여부를 함께 내려준다. */
    private static Long userId(User user) {
        return user == null ? null : user.getId();
    }
}


