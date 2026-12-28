package nailroad.domain.notification.service;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import nailroad.domain.notification.code.NotificationErrorCode;
import nailroad.domain.notification.dto.response.NotificationQueryResponse.ListResponse;
import nailroad.domain.notification.dto.response.NotificationQueryResponse.UnreadResponse;
import nailroad.domain.notification.entity.Notification;
import nailroad.domain.notification.enums.NotificationType;
import nailroad.domain.notification.event.NotificationCreatedEvent;
import nailroad.domain.notification.repository.NotificationRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final EntityManager entityManager;
	private final NotificationRepository notificationRepository;
	private final ApplicationEventPublisher eventPublisher;
	private final UserRepository userRepository;

	public ListResponse getList(Long userId, Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		long maxExclusiveId = Objects.requireNonNullElse(cursor, Long.MAX_VALUE);
		return ListResponse.from(notificationRepository.findPage(userId, maxExclusiveId, PageRequest.ofSize(pageSize)));
	}

	public UnreadResponse getUnread(Long userId) {
		return new UnreadResponse(notificationRepository.existsByUser_IdAndReadFalse(userId));
	}

	/** 내 알림이 아니거나 없는 알림이 하나라도 섞여 있으면 예외로 롤백해 어떤 알림도 읽음 처리하지 않는다. */
	@Transactional
	public void read(Long userId, List<Long> notificationIds) {
		Set<Long> distinctIds = Set.copyOf(notificationIds);
		if (notificationRepository.markAsRead(userId, distinctIds) != distinctIds.size()) {
			throw new CustomException(NotificationErrorCode.NOT_FOUND);
		}
	}

	/** 이미 삭제한 알림이면 그대로 성공한다. */
	@Transactional
	public void delete(Long userId, Long notificationId) {
		notificationRepository.deleteByUserIdAndNotificationId(userId, notificationId);
	}

	/**
	 * 호출한 쪽의 트랜잭션에 참여해 알림을 저장하고, 그 트랜잭션이 커밋되면 푸시를 보낸다.
	 * 탈퇴는 회원의 알림을 지우므로, 탈퇴한 회원에게는 알림을 다시 만들지 않는다.
	 * 탈퇴와 같은 회원 행 잠금을 잡아, 탈퇴가 진행 중이면 끝난 뒤의 상태로 판단한다.
	 * 알림만 건너뛰고 호출한 쪽의 처리(예: 견적 답변)는 그대로 남는다.
	 */
	@Transactional
	public void notify(Long receiverId, NotificationType type, String title, String body, Long targetId) {
		boolean active = userRepository.findByIdForUpdate(receiverId)
			.filter(receiver -> receiver.getDeletedAt() == null)
			.isPresent();
		if (!active) {
			return;
		}
		notificationRepository.save(Notification.builder()
			.user(entityManager.getReference(User.class, receiverId))
			.type(type)
			.title(title)
			.body(body)
			.targetId(targetId)
			.build());
		eventPublisher.publishEvent(new NotificationCreatedEvent(receiverId, type, title, body, targetId));
	}
}
