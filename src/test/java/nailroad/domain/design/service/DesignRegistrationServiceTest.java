package nailroad.domain.design.service;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import java.util.Optional;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.request.DesignRegistrationRequest;
import nailroad.domain.design.dto.response.DesignRegistrationResponse;
import nailroad.domain.design.dto.response.FilterItem;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.entity.DesignFilter;
import nailroad.domain.design.entity.FilterOption;
import nailroad.domain.design.enums.FilterSource;
import nailroad.domain.design.enums.FilterType;
import nailroad.domain.design.integration.DesignClassifierClient;
import nailroad.domain.design.integration.DesignClassifierClient.DesignClassification;
import nailroad.domain.design.repository.DesignFilterRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.FilterOptionRepository;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.shop.code.ShopErrorCode;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.global.code.BaseErrorCode;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DesignRegistrationServiceTest {

	private static final long OWNER_ID = 7L;
	private static final long SHOP_ID = 17L;
	private static final long DESIGN_ID = 41L;
	private static final String IMAGE_KEY = "designs/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg";

	private final ShopRepository shops = mock(ShopRepository.class);
	private final DesignRepository designs = mock(DesignRepository.class);
	private final DesignFilterRepository designFilters = mock(DesignFilterRepository.class);
	private final FilterOptionRepository filterOptions = mock(FilterOptionRepository.class);
	private final DesignClassifierClient classifier = mock(DesignClassifierClient.class);
	private final CloudFrontImageUrlService imageUrls = mock(CloudFrontImageUrlService.class);
	private final DesignRegistrationService service = new DesignRegistrationService(shops, designs, designFilters,
		filterOptions, classifier, imageUrls, new TransactionTemplate(mock(PlatformTransactionManager.class)));

	private final User owner = mock(User.class);
	private final DesignRegistrationRequest request =
		new DesignRegistrationRequest("밀키 누드 웨딩 네일", IMAGE_KEY, 1080, 1350);
	private final DesignClassification classification = new DesignClassification(
		List.of("SYRUP"), List.of("SQUOVAL"), List.of("NUDE"), List.of("PURE_NAIL", "WEDDING_NAIL"), "gpt-6-luna");

	@BeforeEach
	void setUp() {
		when(owner.getId()).thenReturn(OWNER_ID);
		when(shops.findByIdAndDeletedAtIsNull(SHOP_ID)).thenReturn(Optional.of(shop(ShopApprovalStatus.APPROVED)));
		when(shops.findByIdForUpdate(SHOP_ID)).thenReturn(Optional.of(shop(ShopApprovalStatus.APPROVED)));
		when(designs.findMaxSortOrder(SHOP_ID)).thenReturn(3);
		when(filterOptions.findByExposedTrueOrderByFilterTypeAscSortOrderAsc()).thenReturn(List.of(
			option(FilterType.STYLE, "ONE_TONE", "원톤"),
			option(FilterType.STYLE, "SYRUP", "시럽"),
			option(FilterType.SHAPE, "SQUOVAL", "스퀘어오벌"),
			option(FilterType.COLOR, "NUDE", "누드"),
			option(FilterType.COLOR, "PINK", "핑크"),
			option(FilterType.HASHTAG, "PURE_NAIL", "#청순네일"),
			option(FilterType.HASHTAG, "WEDDING_NAIL", "#웨딩네일")
		));
		when(designs.save(any(Design.class))).thenAnswer(invocation -> {
			Design design = invocation.getArgument(0);
			ReflectionTestUtils.setField(design, "id", DESIGN_ID);
			return design;
		});
		when(imageUrls.readUrl(IMAGE_KEY)).thenReturn("https://images.example.com/" + IMAGE_KEY);
	}

	// 디자인 이름을 설명으로 보내 분류하고, 디자인과 AI가 고른 필터를 함께 저장하는지 확인한다.
	@Test
	@SuppressWarnings("unchecked")
	void savesDesignWithFiltersSelectedByAi() {
		when(classifier.classify(IMAGE_KEY, request.name())).thenReturn(classification);

		DesignRegistrationResponse response = service.register(OWNER_ID, SHOP_ID, request);

		ArgumentCaptor<Design> design = ArgumentCaptor.forClass(Design.class);
		verify(designs).save(design.capture());
		assertEquals(request.name(), design.getValue().getName());
		assertEquals(IMAGE_KEY, design.getValue().getDesignImageUrl());
		assertEquals(1080, design.getValue().getImageWidth());
		assertEquals(1350, design.getValue().getImageHeight());
		assertEquals(4, design.getValue().getSortOrder());

		ArgumentCaptor<List<DesignFilter>> filters = ArgumentCaptor.forClass(List.class);
		verify(designFilters).saveAll(filters.capture());
		assertEquals(List.of("NUDE", "PURE_NAIL", "SQUOVAL", "SYRUP", "WEDDING_NAIL"),
			filters.getValue().stream().map(filter -> filter.getFilterOption().getCode()).sorted().toList());
		filters.getValue().forEach(filter -> {
			assertSame(design.getValue(), filter.getDesign());
			assertEquals(FilterSource.AI, filter.getSource());
		});

		assertEquals(new DesignRegistrationResponse(DESIGN_ID, SHOP_ID, request.name(),
			"https://images.example.com/" + IMAGE_KEY, 1080, 1350,
			List.of(new FilterItem("SYRUP", "시럽")),
			List.of(new FilterItem("SQUOVAL", "스퀘어오벌")),
			List.of(new FilterItem("NUDE", "누드")),
			List.of(new FilterItem("PURE_NAIL", "#청순네일"), new FilterItem("WEDDING_NAIL", "#웨딩네일"))
		), response);
	}

	// 이름을 보내지 않거나 비워서 보내도 요청 검증을 통과하고, 이름 없이 저장하는지 확인한다.
	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", " "})
	void savesDesignWithoutName(String name) {
		DesignRegistrationRequest unnamed = new DesignRegistrationRequest(name, IMAGE_KEY, 1080, 1350);
		when(classifier.classify(IMAGE_KEY, name)).thenReturn(classification);

		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			assertTrue(factory.getValidator().validate(unnamed).isEmpty());
		}
		assertNull(service.register(OWNER_ID, SHOP_ID, unnamed).name());
	}

	// 타인 소유 샵에는 분류를 요청하지 않고 거부하는지 확인한다.
	@Test
	void rejectsShopsTheUserDoesNotOwn() {
		assertError(DesignErrorCode.NOT_SHOP_OWNER, () -> service.register(OWNER_ID + 1, SHOP_ID, request));
		verifyNoInteractions(classifier, designs, designFilters);
	}

	// 승인되지 않은 샵에는 분류를 요청하지 않고 거부하는지 확인한다.
	@Test
	void rejectsUnapprovedShops() {
		when(shops.findByIdAndDeletedAtIsNull(SHOP_ID)).thenReturn(Optional.of(shop(ShopApprovalStatus.PENDING)));

		assertError(DesignErrorCode.SHOP_NOT_APPROVED, () -> service.register(OWNER_ID, SHOP_ID, request));
		verifyNoInteractions(classifier, designs, designFilters);
	}

	// 관리자는 샵 소유자가 아니어도 같은 방식으로 디자인을 등록하는지 확인한다.
	@Test
	void registersDesignByAdmin() {
		when(classifier.classify(IMAGE_KEY, request.name())).thenReturn(classification);

		DesignRegistrationResponse response = service.registerByAdmin(SHOP_ID, request);

		assertEquals(DESIGN_ID, response.designId());
		assertEquals(SHOP_ID, response.shopId());
		verify(designFilters).saveAll(any());
	}

	// 관리자도 승인되지 않은 샵에는 등록할 수 없는지 확인한다.
	@Test
	void rejectsUnapprovedShopsByAdmin() {
		when(shops.findByIdAndDeletedAtIsNull(SHOP_ID)).thenReturn(Optional.of(shop(ShopApprovalStatus.PENDING)));

		assertError(DesignErrorCode.SHOP_NOT_APPROVED, () -> service.registerByAdmin(SHOP_ID, request));
		verifyNoInteractions(classifier, designs, designFilters);
	}

	// 없는 샵이면 찾을 수 없음으로 거부하는지 확인한다.
	@Test
	void rejectsMissingShops() {
		when(shops.findByIdAndDeletedAtIsNull(SHOP_ID)).thenReturn(Optional.empty());

		assertError(ShopErrorCode.NOT_FOUND, () -> service.register(OWNER_ID, SHOP_ID, request));
		verifyNoInteractions(classifier);
	}

	// 이 샵의 디자인 경로로 발급한 키가 아니면 분류 서버에 보내지 않는지 확인한다.
	@ParameterizedTest
	@ValueSource(strings = {
		"designs/18/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg",
		"designs/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg",
		"shops/17/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg",
		"designs/17/../18/2b1f7a0e-3c4d-4e5f-8a9b-0c1d2e3f4a5b.jpg",
		"designs/17/photo.jpg"
	})
	void rejectsImageKeysOutsideTheShopsDesignPath(String imageKey) {
		DesignRegistrationRequest otherKey = new DesignRegistrationRequest("네일", imageKey, 1080, 1350);

		assertError(DesignErrorCode.INVALID_IMAGE_KEY, () -> service.register(OWNER_ID, SHOP_ID, otherKey));
		verifyNoInteractions(classifier, designs);
	}

	// 분류에 실패하면 디자인을 저장하지 않는지 확인한다.
	@Test
	void doesNotSaveDesignWhenClassificationFails() {
		when(classifier.classify(anyString(), anyString()))
			.thenThrow(new CustomException(DesignErrorCode.CLASSIFIER_UNAVAILABLE));

		assertError(DesignErrorCode.CLASSIFIER_UNAVAILABLE, () -> service.register(OWNER_ID, SHOP_ID, request));
		verify(designs, never()).save(any());
		verifyNoInteractions(designFilters);
	}

	// 노출 중이 아니거나 없는 코드가 오면 저장하지 않는지 확인한다.
	@Test
	void rejectsCodesThatAreNotExposedOptions() {
		when(classifier.classify(anyString(), anyString())).thenReturn(new DesignClassification(
			List.of("SYRUP"), List.of("SQUOVAL"), List.of("NUDE"), List.of("AUTUMN_NAIL"), "gpt-6-luna"));

		assertError(DesignErrorCode.CLASSIFICATION_FAILED, () -> service.register(OWNER_ID, SHOP_ID, request));
		verify(designs, never()).save(any());
	}

	// 종류마다 1개 이상, 컬러는 정확히 1개라는 규칙을 어기면 저장하지 않는지 확인한다.
	@Test
	void rejectsClassificationsThatBreakCountRules() {
		when(classifier.classify(anyString(), anyString())).thenReturn(
			new DesignClassification(List.of("SYRUP"), List.of(), List.of("NUDE"), List.of("PURE_NAIL"), "m"),
			new DesignClassification(List.of("SYRUP"), List.of("SQUOVAL"), List.of("NUDE", "PINK"),
				List.of("PURE_NAIL"), "m"),
			new DesignClassification(List.of("SYRUP"), List.of("SQUOVAL"), List.of("NUDE"), null, "m"));

		for (int i = 0; i < 3; i++) {
			assertError(DesignErrorCode.CLASSIFICATION_FAILED, () -> service.register(OWNER_ID, SHOP_ID, request));
		}
		verify(designs, never()).save(any());
	}

	// 같은 코드가 두 번 오면 필터를 한 번만 저장하는지 확인한다.
	@Test
	@SuppressWarnings("unchecked")
	void savesDuplicatedCodesOnce() {
		when(classifier.classify(anyString(), anyString())).thenReturn(new DesignClassification(
			List.of("SYRUP", "SYRUP"), List.of("SQUOVAL"), List.of("NUDE"), List.of("PURE_NAIL"), "m"));

		service.register(OWNER_ID, SHOP_ID, request);

		ArgumentCaptor<List<DesignFilter>> filters = ArgumentCaptor.forClass(List.class);
		verify(designFilters).saveAll(filters.capture());
		assertEquals(4, filters.getValue().size());
	}

	private Shop shop(ShopApprovalStatus status) {
		Shop shop = Shop.builder().user(owner).approvalStatus(status).build();
		ReflectionTestUtils.setField(shop, "id", SHOP_ID);
		return shop;
	}

	private static FilterOption option(FilterType type, String code, String label) {
		return FilterOption.builder().filterType(type).code(code).label(label).exposed(true).build();
	}

	private static void assertError(BaseErrorCode expected, org.junit.jupiter.api.function.Executable action) {
		CustomException exception = assertThrows(CustomException.class, action);
		assertEquals(expected, exception.getErrorCode());
	}
}
