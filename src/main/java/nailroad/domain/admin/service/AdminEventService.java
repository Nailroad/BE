package nailroad.domain.admin.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.EventCreateRequest;
import nailroad.domain.admin.dto.request.EventUpdateRequest;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminEventQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.AdminImage;
import nailroad.domain.admin.dto.response.EventCreateResponse;
import nailroad.domain.event.code.EventErrorCode;
import nailroad.domain.event.entity.Event;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 홈 상단 배너를 조회하고 등록, 수정, 삭제한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminEventService {

	private final EventRepository eventRepository;
	private final ShopRepository shopRepository;
	private final CloudFrontImageUrlService imageUrlService;

	/** 공개 여부가 없으면 전체를, 있으면 공개하거나 숨긴 배너만 노출 순서대로 조회한다. */
	public ListResponse getList(Boolean visible) {
		List<Event> events = visible == null
			? eventRepository.findAllByOrderByDisplayOrderAscIdDesc()
			: eventRepository.findAllByVisibleOrderByDisplayOrderAscIdDesc(visible);
		List<Item> items = events.stream().map(this::toItem).toList();
		return new ListResponse(items.size(), items);
	}

	private Item toItem(Event event) {
		List<AdminImage> detailImages = event.getDetailImageKeys().stream()
			.map(imageKey -> new AdminImage(imageKey, imageUrlService.readUrl(imageKey)))
			.toList();
		return new Item(event.getId(), event.getTitle(), imageUrlService.readUrl(event.getEventImageUrl()),
			detailImages, event.getStartDate(), event.getEndDate(), event.getDisplayOrder(), event.getVisible(),
			event.getShopId());
	}

	@Transactional
	public EventCreateResponse create(EventCreateRequest request) {
		Event event = Event.builder()
			.title(request.title())
			.eventImageUrl(request.imageKey())
			.detailImageKeys(request.detailImageKeys())
			.startDate(request.startDate())
			.endDate(request.endDate())
			.displayOrder(request.displayOrder())
			.visible(request.visible())
			.shop(request.shopId() == null ? null : findShop(request.shopId()))
			.build();
		validatePeriod(event);
		return new EventCreateResponse(eventRepository.save(event).getId());
	}

	/** 보낸 항목만 바꾼다. 노출 기간은 기존 값과 합친 뒤에 확인한다. 샵 ID로 0을 보내면 샵 연결을 끊는다. */
	@Transactional
	public void update(Long eventId, EventUpdateRequest request) {
		Event event = find(eventId);
		event.update(request.title(), request.imageKey(), request.detailImageKeys(), request.startDate(),
			request.endDate(), request.displayOrder(), request.visible());
		if (request.shopId() != null) {
			event.changeShop(request.shopId() == 0 ? null : findShop(request.shopId()));
		}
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

	/** 고객이 샵 상세를 볼 수 있게 공개된 샵만 연결한다. */
	private Shop findShop(Long shopId) {
		return shopRepository.findPublicShop(shopId)
			.orElseThrow(() -> new CustomException(ShopErrorCode.NOT_FOUND));
	}

	private Event find(Long eventId) {
		return eventRepository.findById(eventId)
			.orElseThrow(() -> new CustomException(EventErrorCode.NOT_FOUND));
	}
}
