package nailroad.domain.user.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.dto.LoginResponse;
import nailroad.domain.terms.dto.TermsResponse;
import nailroad.domain.user.dto.CompleteOnboardingRequest;
import nailroad.domain.user.dto.PhoneVerificationResponse;
import nailroad.domain.user.dto.SendPhoneCodeRequest;
import nailroad.domain.user.dto.VerifyPhoneCodeRequest;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.service.OnboardingService;
import nailroad.domain.user.service.PhoneVerificationService;
import nailroad.domain.user.service.SocialAccountLinkService;
import nailroad.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

	private final PhoneVerificationService phoneVerificationService;
	private final OnboardingService onboardingService;

	@GetMapping("/terms")
	@Operation(summary = "가입 약관 조회")
	public ApiResponse<List<TermsResponse>> terms() {
		return ApiResponse.onSuccess("가입 약관을 조회했습니다.", onboardingService.terms());
	}

	@PostMapping("/phone/send")
	@Operation(summary = "휴대전화 인증번호 발송")
	public ApiResponse<Void> sendPhoneCode(@Parameter(hidden = true) @AuthenticationPrincipal User user,
			@Valid @RequestBody SendPhoneCodeRequest request) {
		phoneVerificationService.send(user.getId(), request.phone());
		return ApiResponse.onSuccess("인증번호를 발송했습니다.");
	}

	@PostMapping("/phone/verify")
	@Operation(summary = "휴대전화 인증번호 확인",
		description = "이미 가입한 번호면 existingProvider에 기존 소셜을 돌려줍니다. 같은 브라우저에서 10분 안에 그 소셜로 로그인하면 지금 소셜 계정이 연결됩니다.")
	public ApiResponse<PhoneVerificationResponse> verifyPhoneCode(@Parameter(hidden = true) @AuthenticationPrincipal User user,
			@Valid @RequestBody VerifyPhoneCodeRequest request, HttpServletRequest httpRequest) {
		AuthProvider existingProvider = phoneVerificationService.verify(user.getId(), request.phone(), request.code());
		if (existingProvider != null) {
			// 이 브라우저에서 기존 계정으로 로그인하는지 확인하기 위해 세션에 남긴다.
			httpRequest.getSession().setAttribute(SocialAccountLinkService.PENDING_USER_ID, user.getId());
		}
		return ApiResponse.onSuccess("휴대전화 인증이 완료되었습니다.", new PhoneVerificationResponse(existingProvider));
	}

	@PostMapping
	@Operation(summary = "회원가입 추가정보 입력")
	public ApiResponse<LoginResponse> complete(@Parameter(hidden = true) @AuthenticationPrincipal User user,
			@Valid @RequestBody CompleteOnboardingRequest request) {
		return ApiResponse.onSuccess("회원가입이 완료되었습니다.", onboardingService.complete(user.getId(), request));
	}
}
