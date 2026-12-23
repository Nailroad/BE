package nailroad.domain.user.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.dto.LoginResponse;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.terms.code.TermsErrorCode;
import nailroad.domain.terms.dto.TermsResponse;
import nailroad.domain.terms.entity.AccountTerms;
import nailroad.domain.terms.entity.Terms;
import nailroad.domain.terms.exception.TermsException;
import nailroad.domain.terms.repository.AccountTermsRepository;
import nailroad.domain.terms.repository.TermsRepository;
import nailroad.domain.user.dto.CompleteOnboardingRequest;
import nailroad.domain.user.code.PhoneErrorCode;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.exception.PhoneException;
import nailroad.domain.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OnboardingService {
	private static final Pattern TERM_VERSION = Pattern.compile("(.+)-v(\\d+)");

	private final TermsRepository termsRepository;
	private final AccountTermsRepository accountTermsRepository;
	private final UserRepository userRepository;
	private final PhoneVerificationService phoneVerificationService;
	private final PhoneNumberLock phoneNumberLock;

	@Transactional(readOnly = true)
	public List<TermsResponse> terms() {
		return currentTerms().stream().map(TermsResponse::from).toList();
	}

	@Transactional
	public LoginResponse complete(Long userId, CompleteOnboardingRequest request) {
		User user = userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new AuthException(AuthErrorCode.USER_NOT_FOUND));
		if (user.getOnboardingCompletedAt() != null) {
			throw new AuthException(AuthErrorCode.ONBOARDING_ALREADY_COMPLETE);
		}
		List<Terms> terms = currentTerms();
		Map<Long, Boolean> submitted = validateAgreements(terms, request.agreements());
		String phone = phoneVerificationService.consumeVerified(userId, request.phone());
		phoneNumberLock.lock(phone);
		if (userRepository.existsByPhoneAndIdNot(phone, userId)) {
			throw new PhoneException(PhoneErrorCode.PHONE_ALREADY_REGISTERED);
		}
		LocalDateTime now = LocalDateTime.now();
		List<AccountTerms> records = new ArrayList<>();
		for (Terms term : terms) {
			Boolean agreed = submitted.get(term.getId());
			if (agreed != null) {
				records.add(AccountTerms.builder()
					.terms(term).user(user).agreed(agreed).recordedAt(now).build());
			}
		}
		accountTermsRepository.saveAll(records);
		user.completeOnboarding(request.accountType(), request.name().strip(), phone, now);
		return LoginResponse.from(user);
	}

	private List<Terms> currentTerms() {
		Map<String, Terms> current = new LinkedHashMap<>();
		for (Terms term : termsRepository.findAllByOrderByIdAsc()) {
			String version = term.getTermsVersion();
			Matcher matcher = TERM_VERSION.matcher(version);
			String type = matcher.matches() ? matcher.group(1) : version;
			Terms previous = current.get(type);
			if (previous == null || versionNumber(version) > versionNumber(previous.getTermsVersion())) {
				current.put(type, term);
			}
		}
		return current.values().stream().sorted(Comparator.comparing(Terms::getId)).toList();
	}

	private int versionNumber(String version) {
		Matcher matcher = TERM_VERSION.matcher(version);
		return matcher.matches() ? Integer.parseInt(matcher.group(2)) : 0;
	}

	private Map<Long, Boolean> validateAgreements(List<Terms> terms,
			List<CompleteOnboardingRequest.TermAgreement> agreements) {
		if (terms.isEmpty() || terms.stream().noneMatch(term -> Boolean.TRUE.equals(term.getRequired()))) {
			throw new TermsException(TermsErrorCode.NOT_CONFIGURED);
		}
		Map<Long, Terms> known = new HashMap<>();
		for (Terms term : terms) {
			known.put(term.getId(), term);
		}
		Map<Long, Boolean> submitted = new HashMap<>();
		for (var agreement : agreements) {
			if (!known.containsKey(agreement.termId())) {
				throw new TermsException(TermsErrorCode.UNKNOWN_TERM);
			}
			if (submitted.putIfAbsent(agreement.termId(), agreement.agreed()) != null) {
				throw new TermsException(TermsErrorCode.DUPLICATE_TERM);
			}
		}
		for (Terms term : terms) {
			if (Boolean.TRUE.equals(term.getRequired()) && !Boolean.TRUE.equals(submitted.get(term.getId()))) {
				throw new TermsException(TermsErrorCode.REQUIRED_NOT_AGREED);
			}
		}
		return submitted;
	}
}
