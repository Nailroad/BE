package nailroad.domain.user.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.user.dto.MyLikeResponse.DesignItem;
import nailroad.domain.user.dto.MyLikeResponse.LikePage;
import nailroad.domain.user.dto.MyLikeResponse.ShopItem;
import nailroad.domain.user.dto.PreferredTagsRequest;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.service.MyLikeService;
import nailroad.domain.user.service.UserPreferenceService;
import nailroad.domain.user.service.UserWithdrawalService;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.util.AuthCookieUtil;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@Tag(name = "User", description = "회원 API")
public class UserController {

	private final UserWithdrawalService userWithdrawalService;
	private final MyLikeService myLikeService;
	private final UserPreferenceService userPreferenceService;
	private final AuthCookieUtil authCookieUtil;

	@DeleteMapping("/me")
	@Operation(summary = "회원 탈퇴",
		description = "진행 중인 예약, 환불이 끝나지 않은 예약, 등록한 샵이 있으면 탈퇴할 수 없습니다. 탈퇴하면 리프레시 토큰 쿠키도 만료시킵니다.")
	public ApiResponse<Void> withdraw(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		HttpServletResponse response
	) {
		userWithdrawalService.withdraw(requireUserId(user));
		response.addHeader(HttpHeaders.SET_COOKIE, authCookieUtil.clearRefreshToken().toString());
		return ApiResponse.onSuccess("회원 탈퇴가 완료되었습니다.");
	}

	@GetMapping("/me/likes/designs")
	@Operation(summary = "찜한 디자인 목록 조회", description = """
		찜한 디자인을 최근에 찜한 순으로 조회합니다.
		다음 페이지는 응답의 nextCursor를 cursor에 담아 요청합니다. nextCursor가 null이면 마지막 페이지입니다.
		""")
	public ApiResponse<LikePage<DesignItem>> getDesignLikes(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("찜한 디자인을 조회했습니다.", myLikeService.getDesignLikes(requireUserId(user), cursor, size));
	}

	@GetMapping("/me/likes/shops")
	@Operation(summary = "찜한 네일샵 목록 조회", description = """
		찜한 네일샵을 최근에 찜한 순으로 조회합니다.
		다음 페이지는 응답의 nextCursor를 cursor에 담아 요청합니다. nextCursor가 null이면 마지막 페이지입니다.
		""")
	public ApiResponse<LikePage<ShopItem>> getShopLikes(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 비워 둡니다.") @RequestParam(required = false) Long cursor,
		@Parameter(description = "한 번에 조회할 개수 (기본 20, 최대 100)") @RequestParam(required = false) Integer size
	) {
		return ApiResponse.onSuccess("찜한 네일샵을 조회했습니다.", myLikeService.getShopLikes(requireUserId(user), cursor, size));
	}

	@PatchMapping("/me/preferred-tags")
	@Operation(summary = "취향 해시태그 저장", description = """
		온보딩 취향 선택에서 고른 사진들의 해시태그 code를 보냅니다. 보낸 목록으로 바꾸며, 건너뛰기를 누르면 호출하지 않습니다.
		없는 code를 보내면 400을 응답합니다.
		""")
	public ApiResponse<Void> changePreferredTags(
		@Parameter(hidden = true) @AuthenticationPrincipal User user,
		@Valid @RequestBody PreferredTagsRequest request
	) {
		userPreferenceService.changePreferredTags(requireUserId(user), request.tagNames());
		return ApiResponse.onSuccess("취향 해시태그를 저장했습니다.");
	}

	private static Long requireUserId(User user) {
		if (user == null) {
			throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
		}
		return user.getId();
	}
}
