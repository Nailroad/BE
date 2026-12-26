package nailroad.domain.image.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nailroad.domain.image.code.ImageErrorCode;
import nailroad.domain.image.dto.ImageUploadUrlRequest;
import nailroad.domain.image.dto.ImageUploadUrlResponse;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.image.service.ImageUploadUrlService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.filter.JwtAuthFilter;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/images")
@RequiredArgsConstructor
@Tag(name = "Image", description = "이미지 업로드 API")
public class ImageController {

    private final ImageUploadUrlService imageUploadUrlService;

    @PostMapping(path = "/presigned-url", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "이미지 업로드 URL 발급",
            description = """
                    요청한 파일 순서대로 업로드 URL을 발급합니다. 각 URL에 해당 파일을 PUT으로 전송합니다.
                    SHOP과 DESIGN은 승인된 샵의 소유자가 shopId를 전달해야 합니다. DESIGN은 designs/{shopId} 경로로 발급합니다.
                    ESTIMATE는 매칭(직접 업로드) 견적 요청 이미지이며, 로그인한 회원의 경로(estimates/{userId})로 발급합니다.
                    REVIEW는 리뷰 사진이며, 로그인한 회원의 경로(reviews/{userId})로 발급합니다.
                    EVENT(홈 배너)와 MAGAZINE(매거진)은 관리자 토큰으로만, 나머지는 회원 토큰으로 발급합니다.
                    DESIGN은 관리자도 발급받을 수 있고, 이때는 샵 소유자가 아니어도 됩니다.
                    """)
    public ApiResponse<ImageUploadUrlResponse> issueUploadUrl(
            @Parameter(hidden = true) @AuthenticationPrincipal Object principal,
            @Valid @RequestBody ImageUploadUrlRequest request
    ) {
        if (principal == null) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }

        ImagePurpose purpose = parsePurpose(request.purpose());
        boolean isAdmin = JwtAuthFilter.ADMIN_PRINCIPAL.equals(principal);
        boolean allowed = isAdmin
                ? purpose.isAdminOnly() || purpose == ImagePurpose.DESIGN
                : principal instanceof User && !purpose.isAdminOnly();
        if (!allowed) {
            throw new CustomException(GlobalErrorCode.FORBIDDEN);
        }

        Long userId = principal instanceof User user ? user.getId() : null;
        ImageUploadUrlResponse response = switch (purpose) {
            case SHOP -> imageUploadUrlService.issueForShop(userId, request.shopId(), request.files());
            case DESIGN -> isAdmin
                    ? imageUploadUrlService.issueForDesignByAdmin(request.shopId(), request.files())
                    : imageUploadUrlService.issueForDesign(userId, request.shopId(), request.files());
            case ESTIMATE -> imageUploadUrlService.issueForEstimate(userId, request.files());
            case REVIEW -> imageUploadUrlService.issueForReview(userId, request.files());
            default -> imageUploadUrlService.issue(purpose, request.files());
        };
        return ApiResponse.onSuccess("이미지 업로드 URL을 발급했습니다.", response);
    }

    private ImagePurpose parsePurpose(String purpose) {
        try {
            return ImagePurpose.valueOf(purpose);
        } catch (IllegalArgumentException exception) {
            throw new CustomException(ImageErrorCode.INVALID_PURPOSE);
        }
    }
}
