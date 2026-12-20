package nailroad.domain.admin.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.AdminEventQueryResponse.Item;
import nailroad.domain.admin.dto.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.dto.EventCreateRequest;
import nailroad.domain.admin.dto.EventCreateResponse;
import nailroad.domain.admin.dto.EventUpdateRequest;
import nailroad.domain.event.code.EventErrorCode;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 홈 상단 배너를 조회하고 등록, 수정, 삭제한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminEventService {

	private final EventRepository eventRepository;
	private final CloudFrontImageUrlService imageUrlService;

	/** 공개 여부가 없으면 전체를, 있으면 공개하거나 숨긴 배너만 노출 순서대로 조회한다. */
	public ListResponse getList(Boolean visible) {
		List<Event> events = visible == null
			? eventRepository.findAllByOrderByDisplayOrderAscIdDesc()
			: eventRepository.findAllByVisibleOrderByDisplayOrderAscIdDesc(visible);
		List<Item> items = events.stream()
			.map(event -> new Item(event.getId(), event.getTitle(), event.getContent(),
				imageUrlService.readUrl(event.getEventImageUrl()), event.getStartDate(), event.getEndDate(),
				event.getDisplayOrder(), event.getVisible()))
			.toList();
		return new ListResponse(items.size(), items);
	}

	@Transactional
	public EventCreateResponse create(EventCreateRequest request) {
		Event event = Event.builder()
			.title(request.title())
			.content(request.content())
			.eventImageUrl(request.imageKey())
			.startDate(request.startDate())
			.endDate(request.endDate())
			.displayOrder(request.displayOrder())
			.visible(request.visible())
			.build();
		validatePeriod(event);
		return new EventCreateResponse(eventRepository.save(event).getId());
	}

	/** 보낸 항목만 바꾼다. 노출 기간은 기존 값과 합친 뒤에 확인한다. */
	@Transactional
	public void update(Long eventId, EventUpdateRequest request) {
		Event event = find(eventId);
		event.update(request.title(), request.content(), request.imageKey(), request.startDate(), request.endDate(),
			request.displayOrder(), request.visible());
		validatePeriod(event);
	}

	@Transactional
	public void delete(Long eventId) {
		eventRepository.delete(find(eventId));
	}

	private void validatePeriod(Event event) {
		if (event.getEndDate().isBefore(event.getStartDate())) {
			throw new CustomException(EventErrorCode.INVALID_PERIOD);
		}
	}

	private Event find(Long eventId) {
		return eventRepository.findById(eventId)
			.orElseThrow(() -> new CustomException(EventErrorCode.NOT_FOUND));
	}
}
