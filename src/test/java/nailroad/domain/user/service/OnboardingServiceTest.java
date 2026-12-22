package nailroad.domain.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.dto.LoginResponse;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.terms.entity.Terms;
import nailroad.domain.terms.exception.TermsException;
import nailroad.domain.terms.repository.AccountTermsRepository;
import nailroad.domain.terms.repository.TermsRepository;
import nailroad.domain.user.dto.CompleteOnboardingRequest.TermAgreement;
import nailroad.domain.user.dto.CompleteOnboardingRequest;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.code.PhoneErrorCode;
import nailroad.domain.user.exception.PhoneException;
import nailroad.domain.user.enums.AccountType;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OnboardingServiceTest {

	private final TermsRepository termsRepository = mock(TermsRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final PhoneVerificationService phoneVerificationService = mock(PhoneVerificationService.class);
	private final PhoneNumberLock phoneNumberLock = mock(PhoneNumberLock.class);
	private final OnboardingService service = new OnboardingService(termsRepository,
		mock(AccountTermsRepository.class), userRepository, phoneVerificationService, phoneNumberLock);

	private User user;

	@BeforeEach
	void setUp() {
		user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId("123").name("카카오닉네임").build();
		ReflectionTestUtils.setField(user, "id", 42L);
		when(userRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(user));
		when(termsRepository.findAllByOrderByIdAsc()).thenReturn(List.of(
			term(1L, "service-v1", true), term(2L, "privacy-v1", false)));
		when(phoneVerificationService.consumeVerified(42L, "010-1234-5678")).thenReturn("01012345678");
	}

	// 가입을 완료하면 회원 유형과 전화번호를 저장하고, 카카오 닉네임을 앞뒤 공백을 뺀 입력한 이름으로 바꾸는지 확인한다.
	@Test
	void savesAccountTypeNameAndPhoneTogetherOnCompletion() {
		LoginResponse response = service.complete(42L, request(AccountType.SHOP_OWNER, true));

		assertEquals(AccountType.SHOP_OWNER, response.accountType());
		assertTrue(response.onboardingComplete());
		assertEquals("김민지", user.getName());
		assertEquals("01012345678", user.getPhone());
		verify(phoneNumberLock).lock("01012345678");
	}

	// 탈퇴한 회원은 온보딩을 완료하지 않고, 휴대전화 인증도 소모하지 않는지 확인한다.
	@Test
	void rejectsCompletionForWithdrawnUser() {
		user.withdraw(LocalDateTime.now());

		AuthException exception = assertThrows(AuthException.class,
			() -> service.complete(42L, request(AccountType.CUSTOMER, true)));

		assertEquals(AuthErrorCode.USER_NOT_FOUND, exception.getErrorCode());
		verify(phoneVerificationService, never()).consumeVerified(any(), any());
	}

	@Test
	void cannotCompleteTwice() {
		service.complete(42L, request(AccountType.CUSTOMER, true));

		assertThrows(AuthException.class, () -> service.complete(42L, request(AccountType.SHOP_OWNER, true)));
		assertEquals(AccountType.CUSTOMER, user.getAccountType());
	}

	@Test
	void requiredTermMustBeAgreed() {
		assertThrows(TermsException.class, () -> service.complete(42L, request(AccountType.CUSTOMER, false)));
		assertEquals(null, user.getAccountType());
	}

	@Test
	void returnsOnlyLatestTermOfEachTypeInStableOrder() {
		when(termsRepository.findAllByOrderByIdAsc()).thenReturn(List.of(
			term(1L, "service-v1", true), term(2L, "privacy-v1", true),
			term(3L, "service-v10", true), term(4L, "privacy-v2", true)));

		assertEquals(List.of(3L, 4L), service.terms().stream().map(response -> response.termId()).toList());
	}

	@Test
	void rejectsAgreementForSupersededTerm() {
		when(termsRepository.findAllByOrderByIdAsc()).thenReturn(List.of(
			term(1L, "service-v1", true), term(2L, "privacy-v1", false),
			term(3L, "service-v2", true)));

		assertThrows(TermsException.class,
			() -> service.complete(42L, request(AccountType.CUSTOMER, true)));
	}

	@Test
	void rejectsAlreadyRegisteredPhone() {
		when(userRepository.existsByPhoneAndIdNot("01012345678", 42L)).thenReturn(true);

		PhoneException exception = assertThrows(PhoneException.class,
			() -> service.complete(42L, request(AccountType.CUSTOMER, true)));
		assertEquals(PhoneErrorCode.PHONE_ALREADY_REGISTERED, exception.getErrorCode());
	}

	private CompleteOnboardingRequest request(AccountType type, boolean agreeRequired) {
		return new CompleteOnboardingRequest(type, " 김민지 ", "010-1234-5678",
			List.of(new TermAgreement(1L, agreeRequired), new TermAgreement(2L, false)));
	}

	private Terms term(Long id, String version, boolean required) {
		Terms term = Terms.builder().termsVersion(version).content("내용").required(required).build();
		ReflectionTestUtils.setField(term, "id", id);
		return term;
	}
}
