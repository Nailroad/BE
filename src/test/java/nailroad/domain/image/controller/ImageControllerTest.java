package nailroad.domain.image.controller;

import java.util.List;
import nailroad.domain.image.code.ImageErrorCode;
import nailroad.domain.image.dto.ImageUploadUrlRequest;
import nailroad.domain.image.dto.ImageUploadUrlRequest.FileMetadata;
import nailroad.domain.image.dto.ImageUploadUrlResponse;
import nailroad.domain.image.dto.ImageUploadUrlResponse.UploadItem;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.image.service.ImageUploadUrlService;
import nailroad.domain.user.entity.User;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import nailroad.global.response.ApiResponse;
import nailroad.global.security.filter.JwtAuthFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ImageControllerTest {

    private static final List<FileMetadata> FILES = List.of(
            new FileMetadata("image/jpeg", 2048L),
            new FileMetadata("image/heic", 4096L)
    );
    private static final ImageUploadUrlRequest REQUEST = new ImageUploadUrlRequest("DESIGNER", null, FILES);

    private final ImageUploadUrlService service = mock(ImageUploadUrlService.class);
    private final ImageController controller = new ImageController(service);
    private final User user = mock(User.class);

    // 업로드 용도와 파일 목록을 서비스에 전달하고 발급 결과를 반환하는지 확인합니다.
    @Test
    void passesPurposeAndAllFilesToService() {
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of(
                new UploadItem("https://test.example/photo.jpg", "designers/photo.jpg", 300),
                new UploadItem("https://test.example/photo.heic", "designers/photo.heic", 300)
        ));
        when(service.issue(ImagePurpose.DESIGNER, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(user, REQUEST);

        assertEquals("COMMON200", response.getCode());
        assertSame(issued, response.getResult());
        verify(service).issue(ImagePurpose.DESIGNER, FILES);
    }

    // 디자인 이미지 요청의 인증된 사용자 ID와 샵 ID를 서비스에 전달하는지 확인합니다.
    @Test
    void passesAuthenticatedUserIdAndShopIdForDesignImages() {
        ImageUploadUrlRequest request = new ImageUploadUrlRequest("DESIGN", 17L, FILES);
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of(
                new UploadItem("https://test.example/photo.jpg", "designs/17/photo.jpg", 300)
        ));
        when(user.getId()).thenReturn(7L);
        when(service.issueForDesign(7L, 17L, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(user, request);

        assertSame(issued, response.getResult());
        verify(service).issueForDesign(7L, 17L, FILES);
    }

    // 샵 사진 요청의 인증된 사용자 ID와 샵 ID를 서비스에 전달하는지 확인합니다.
    @Test
    void passesAuthenticatedUserIdAndShopIdToService() {
        ImageUploadUrlRequest request = new ImageUploadUrlRequest("SHOP", 17L, FILES);
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of(
                new UploadItem("https://test.example/photo.jpg", "shops/17/photo.jpg", 300),
                new UploadItem("https://test.example/photo.heic", "shops/17/photo.heic", 300)
        ));
        when(user.getId()).thenReturn(7L);
        when(service.issueForShop(7L, 17L, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(user, request);

        assertEquals("COMMON200", response.getCode());
        assertSame(issued, response.getResult());
        verify(service).issueForShop(7L, 17L, FILES);
    }

    // 견적 이미지 요청이면 인증된 사용자 ID로 회원 경로 발급을 요청하는지 확인합니다.
    @Test
    void passesAuthenticatedUserIdForEstimateImages() {
        ImageUploadUrlRequest request = new ImageUploadUrlRequest("ESTIMATE", null, FILES);
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of(
                new UploadItem("https://test.example/photo.jpg", "estimates/7/photo.jpg", 300)
        ));
        when(user.getId()).thenReturn(7L);
        when(service.issueForEstimate(7L, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(user, request);

        assertSame(issued, response.getResult());
        verify(service).issueForEstimate(7L, FILES);
    }

    // 리뷰 사진 요청이면 인증된 사용자 ID로 회원 경로 발급을 요청하는지 확인합니다.
    @Test
    void passesAuthenticatedUserIdForReviewImages() {
        ImageUploadUrlRequest request = new ImageUploadUrlRequest("REVIEW", null, FILES);
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of(
                new UploadItem("https://test.example/photo.jpg", "reviews/7/photo.jpg", 300)
        ));
        when(user.getId()).thenReturn(7L);
        when(service.issueForReview(7L, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(user, request);

        assertSame(issued, response.getResult());
        verify(service).issueForReview(7L, FILES);
    }

    // 배너와 매거진 이미지는 관리자에게 발급하는지 확인합니다.
    @ParameterizedTest
    @EnumSource(value = ImagePurpose.class, names = {"EVENT", "MAGAZINE"})
    void issuesContentImagesToAdmin(ImagePurpose purpose) {
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of());
        when(service.issue(purpose, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(JwtAuthFilter.ADMIN_PRINCIPAL,
                new ImageUploadUrlRequest(purpose.name(), null, FILES));

        assertSame(issued, response.getResult());
    }

    // 배너와 매거진 이미지는 회원에게 발급하지 않는지 확인합니다.
    @ParameterizedTest
    @EnumSource(value = ImagePurpose.class, names = {"EVENT", "MAGAZINE"})
    void refusesContentImagesToMembers(ImagePurpose purpose) {
        CustomException exception = assertThrows(CustomException.class, () -> controller.issueUploadUrl(user,
                new ImageUploadUrlRequest(purpose.name(), null, FILES)));

        assertEquals(GlobalErrorCode.FORBIDDEN, exception.getErrorCode());
        verifyNoInteractions(service);
    }

    // 관리자의 디자인 이미지 요청은 소유자 확인 없이 샵 ID로 발급하는지 확인합니다.
    @Test
    void issuesDesignImagesToAdmin() {
        ImageUploadUrlResponse issued = new ImageUploadUrlResponse(List.of());
        when(service.issueForDesignByAdmin(17L, FILES)).thenReturn(issued);

        ApiResponse<ImageUploadUrlResponse> response = controller.issueUploadUrl(JwtAuthFilter.ADMIN_PRINCIPAL,
                new ImageUploadUrlRequest("DESIGN", 17L, FILES));

        assertSame(issued, response.getResult());
    }

    // 관리자에게는 배너, 매거진, 디자인 외의 용도로 발급하지 않는지 확인합니다.
    @ParameterizedTest
    @EnumSource(value = ImagePurpose.class, names = {"EVENT", "MAGAZINE", "DESIGN"}, mode = EnumSource.Mode.EXCLUDE)
    void refusesMemberImagesToAdmin(ImagePurpose purpose) {
        CustomException exception = assertThrows(CustomException.class,
                () -> controller.issueUploadUrl(JwtAuthFilter.ADMIN_PRINCIPAL,
                        new ImageUploadUrlRequest(purpose.name(), 17L, FILES)));

        assertEquals(GlobalErrorCode.FORBIDDEN, exception.getErrorCode());
        verifyNoInteractions(service);
    }

    // 인증된 사용자가 없으면 URL 발급을 거절하는지 확인합니다.
    @Test
    void requiresAnAuthenticatedPrincipal() {
        CustomException exception = assertThrows(CustomException.class,
                () -> controller.issueUploadUrl(null, REQUEST));

        assertEquals(GlobalErrorCode.UNAUTHORIZED, exception.getErrorCode());
        verifyNoInteractions(service);
    }

    // 지원하지 않는 용도를 보내면 이미지 용도 오류가 발생하는지 확인합니다.
    @ParameterizedTest
    @ValueSource(strings = {"PROFILE", "0"})
    void rejectsUnsupportedPurpose(String purpose) {
        ImageUploadUrlRequest request = new ImageUploadUrlRequest(purpose, null, FILES);

        CustomException exception = assertThrows(CustomException.class,
                () -> controller.issueUploadUrl(user, request));

        assertEquals(ImageErrorCode.INVALID_PURPOSE, exception.getErrorCode());
        verifyNoInteractions(service);
    }
}
