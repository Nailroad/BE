package nailroad.domain.admin.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import nailroad.domain.admin.dto.request.MagazineCreateRequest;
import nailroad.domain.admin.dto.request.MagazineUpdateRequest;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Image;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.Item;
import nailroad.domain.admin.dto.response.AdminMagazineQueryResponse.ListResponse;
import nailroad.domain.admin.dto.response.MagazineCreateResponse;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.magazine.code.MagazineErrorCode;
import nailroad.domain.magazine.entity.Magazine;
import nailroad.domain.magazine.repository.MagazineRepository;
import nailroad.global.exception.CustomException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 매거진을 조회하고 등록, 수정, 삭제한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMagazineService {

	private final MagazineRepository magazineRepository;
	private final CloudFrontImageUrlService imageUrlService;

	public ListResponse getList() {
		List<Item> items = magazineRepository.findAllByOrderByIdDesc().stream().map(this::toItem).toList();
		return new ListResponse(items.size(), items);
	}

	@Transactional
	public MagazineCreateResponse create(MagazineCreateRequest request) {
		Magazine magazine = new Magazine(request.title(), request.content(), request.imageKeys());
		return new MagazineCreateResponse(magazineRepository.save(magazine).getId());
	}

	@Transactional
	public void update(Long magazineId, MagazineUpdateRequest request) {
		find(magazineId).update(request.title(), request.content(), request.imageKeys(), request.visible());
	}

	@Transactional
	public void delete(Long magazineId) {
		magazineRepository.delete(find(magazineId));
	}

	private Magazine find(Long magazineId) {
		return magazineRepository.findById(magazineId)
			.orElseThrow(() -> new CustomException(MagazineErrorCode.NOT_FOUND));
	}

	private Item toItem(Magazine magazine) {
		List<Image> images = magazine.getImageKeys().stream()
			.map(imageKey -> new Image(imageKey, imageUrlService.readUrl(imageKey)))
			.toList();
		return new Item(magazine.getId(), magazine.getTitle(), magazine.getContent(), images, magazine.isVisible(),
			magazine.getCreatedAt());
	}
}
