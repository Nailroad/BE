package nailroad.domain.user.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserPreferenceService {

	private final UserRepository userRepository;
	private final FilterOptionRepository filterOptionRepository;

	/** 취향 해시태그를 보낸 목록으로 바꾼다. 같은 해시태그는 한 번만, 노출이 꺼진 해시태그도 저장한다. */
	@Transactional
	public void changePreferredTags(Long userId, List<String> tagNames) {
		Set<String> codes = new LinkedHashSet<>(tagNames);
		if (filterOptionRepository.countByFilterTypeAndCodeIn(FilterType.HASHTAG, codes) != codes.size()) {
			throw new CustomException(DesignErrorCode.INVALID_FILTER);
		}
		// 탈퇴와 겹치면 먼저 끝난 쪽을 기다린 뒤 최신 상태로 확인한다. 탈퇴한 회원에 취향을 다시 쓰지 않기 위함이다.
		User user = userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new CustomException(AuthErrorCode.USER_NOT_FOUND));
		user.changePreferredTagNames(codes);
	}
}
