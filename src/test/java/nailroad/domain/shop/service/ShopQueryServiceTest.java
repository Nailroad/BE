package nailroad.domain.shop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.dto.response.DesignerResponse;
import nailroad.domain.shop.entity.Designer;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.repository.DesignerRepository;
import nailroad.domain.shop.repository.ShopLikeRepository;
import nailroad.domain.shop.repository.ShopPriceRepository;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.shop.repository.ShopReviewRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ShopQueryServiceTest {

	private static final long SHOP_ID = 3L;

	private final ShopRepository shopRepository = mock(ShopRepository.class);
	private final ShopPriceRepository shopPriceRepository = mock(ShopPriceRepository.class);
	private final DesignerRepository designerRepository = mock(DesignerRepository.class);
	private final ShopQueryService service = new ShopQueryService(shopRepository, shopPriceRepository,
		designerRepository, mock(ShopReviewRepository.class), mock(ShopLikeRepository.class),
		new CloudFrontImageUrlService("https://images.example.com"));

	// 샵 상세에 샵 디자이너 목록을 등록순으로 함께 내려주는지 확인한다.
	@Test
	void returnsDesignersInDetail() {
		Shop shop = Shop.builder().shopName("오늘네일").build();
		when(shopRepository.findPublicShop(SHOP_ID)).thenReturn(Optional.of(shop));
		Designer designer = Designer.builder().shop(shop).name("수연").profileImageUrl("https://images.example.com/a.jpg")
			.description("아트 전문").specialties(List.of("아트")).build();
		ReflectionTestUtils.setField(designer, "id", 7L);
		when(designerRepository.findAllByShop_IdOrderByIdAsc(SHOP_ID)).thenReturn(List.of(designer));

		assertEquals(List.of(new DesignerResponse(7L, "수연", "https://images.example.com/a.jpg", "아트 전문", List.of("아트"))),
			service.getDetail(null, SHOP_ID).designers());
	}
}
