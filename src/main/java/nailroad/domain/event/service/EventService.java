package nailroad.domain.event.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.event.code.EventErrorCode;
import nailroad.domain.event.dto.EventQueryResponse.Banner;
import nailroad.domain.event.dto.EventQueryResponse.Detail;
import nailroad.domain.event.repository.EventRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개 상태이면서 노출 기간 안에 있는 이벤트를 고객에게 보여준다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventService {

	private final EventRepository eventRepository;
	private final CloudFrontImageUrlService imageUrlService;
	private final Clock clock;

	public List<Banner> getBanners() {
		return eventRepository.findAllShown(LocalDate.now(clock)).stream()
			.map(event -> new Banner(event.getId(), imageUrlService.readUrl(event.getEventImageUrl()),
				event.getShopId()))
			.toList();
	}

	public Detail getDetail(Long eventId) {
		return eventRepository.findShown(eventId, LocalDate.now(clock))
			.map(event -> new Detail(event.getId(), event.getTitle(), imageUrlService.readUrl(event.getEventImageUrl()),
				event.getDetailImageKeys().stream().map(imageUrlService::readUrl).toList(),
				event.getStartDate(), event.getEndDate()))
			.orElseThrow(() -> new CustomException(EventErrorCode.NOT_FOUND));
	}
}
