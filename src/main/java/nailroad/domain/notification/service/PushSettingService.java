package nailroad.domain.notification.service;

import lombok.RequiredArgsConstructor;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.notification.dto.response.PushSettingResponse;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PushSettingService {

	private final UserRepository userRepository;

	@Transactional
	public PushSettingResponse change(Long userId, boolean pushEnabled) {
		// 탈퇴와 겹치면 먼저 끝난 쪽을 기다린 뒤 최신 상태로 확인한다. 읽어둔 옛 값으로 탈퇴를 덮어쓰지 않기 위함이다.
		User user = userRepository.findByIdForUpdate(userId)
			.filter(found -> found.getDeletedAt() == null)
			.orElseThrow(() -> new CustomException(AuthErrorCode.USER_NOT_FOUND));
		user.changePushEnabled(pushEnabled);
		return PushSettingResponse.from(user);
	}
}
