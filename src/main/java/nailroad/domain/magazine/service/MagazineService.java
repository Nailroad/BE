package nailroad.domain.magazine.service;

import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.magazine.code.MagazineErrorCode;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Detail;
import nailroad.domain.magazine.dto.MagazineQueryResponse.Item;
import nailroad.domain.magazine.dto.MagazineQueryResponse.ListResponse;
import nailroad.domain.magazine.entity.Magazine;
import nailroad.domain.magazine.repository.MagazineRepository;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개된 매거진을 고객에게 보여준다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MagazineService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final MagazineRepository magazineRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList(Long cursor, Integer size) {
		int pageSize = Objects.requireNonNullElse(size, DEFAULT_PAGE_SIZE);
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE || (cursor != null && cursor < 1)) {
			throw new CustomException(GlobalErrorCode.BAD_REQUEST);
		}
		Slice<Magazine> page = magazineRepository.findByVisibleTrueAndIdLessThanOrderByIdDesc(
			Objects.requireNonNullElse(cursor, Long.MAX_VALUE), PageRequest.ofSize(pageSize));
		List<Item> items = page.stream()
			.map(magazine -> new Item(magazine.getId(), magazine.getTitle(),
				imageUrlService.readUrl(magazine.getImageKeys().getFirst())))
			.toList();
		return new ListResponse(items, pageSize, page.hasNext(), page.hasNext() ? items.getLast().magazineId() : null);
	}

	public Detail getDetail(Long magazineId) {
		return magazineRepository.findByIdAndVisibleTrue(magazineId)
			.map(magazine -> new Detail(magazine.getId(), magazine.getTitle(), magazine.getContent(),
				magazine.getImageKeys().stream().map(imageUrlService::readUrl).toList()))
			.orElseThrow(() -> new CustomException(MagazineErrorCode.NOT_FOUND));
	}
}
