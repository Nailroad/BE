package nailroad.domain.design.service;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import nailroad.domain.auth.code.AuthErrorCode;
import nailroad.domain.auth.exception.AuthException;
import nailroad.domain.design.code.DesignErrorCode;
import nailroad.domain.design.dto.DesignDetailResponse;
import nailroad.domain.design.entity.Design;
import nailroad.domain.design.repository.DesignLikeRepository;
import nailroad.domain.design.repository.DesignRepository;
import nailroad.domain.design.repository.DesignSearchRepository;
import nailroad.domain.estimate.entity.Estimate;
import nailroad.domain.image.service.CloudFrontImageUrlService;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.shop.entity.Shop;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.repository.ShopRepository;
import nailroad.domain.user.entity.User;
import nailroad.domain.user.enums.AuthProvider;
import nailroad.domain.user.repository.UserRepository;
import nailroad.global.config.JpaAuditingConfig;
import nailroad.global.exception.CustomException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;

@SpringJUnitConfig(DesignLikePersistenceTest.PersistenceConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
	"spring.datasource.url=${DB_URL}",
	"spring.datasource.username=${DB_USERNAME}",
	"spring.datasource.password=${DB_PASSWORD}",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"spring.jpa.properties.jakarta.persistence.create-database-schemas=true"
})
class DesignLikePersistenceTest {

	@DynamicPropertySource
	static void isolateTestSchema(DynamicPropertyRegistry registry) {
		String schema = "design_like_test_" + UUID.randomUUID().toString().replace("-", "");
		registry.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
	}

	@Autowired
	private DesignLikeService service;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private ShopRepository shops;
	@Autowired
	private DesignRepository designs;
	@Autowired
	private DesignService designService;
	@MockitoSpyBean
	private DesignLikeRepository designLikes;
	@MockitoBean
	private CloudFrontImageUrlService imageUrlService;

	@AfterEach
	void cleanUp() {
		designLikes.deleteAll();
		designs.deleteAll();
		shops.deleteAll();
		transactionTemplate.executeWithoutResult(status -> entityManager.createQuery("delete from User").executeUpdate());
	}

	// 승인된 샵의 디자인에 좋아요하면 사용자와 디자인을 연결한 행이 저장되는지 확인한다.
	@Test
	void likesDesignOfApprovedShop() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));

		service.like(customer.getId(), design.getId());

		assertTrue(designLikes.existsByUser_IdAndDesign_Id(customer.getId(), design.getId()));
		assertEquals(1, designLikes.count());
	}

	// 이미 좋아요한 디자인에 다시 좋아요해도 오류 없이 행이 하나만 남는지 확인한다.
	@Test
	void likingTwiceKeepsSingleLike() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));
		service.like(customer.getId(), design.getId());

		assertDoesNotThrow(() -> service.like(customer.getId(), design.getId()));

		assertEquals(1, designLikes.count());
	}

	// 존재 확인 직후 다른 요청이 먼저 저장한 경우에도 오류 없이 행이 하나만 남는지 확인한다.
	@Test
	void likingAfterConcurrentInsertKeepsSingleLike() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));
		service.like(customer.getId(), design.getId());
		doReturn(false).when(designLikes).existsByUser_IdAndDesign_Id(customer.getId(), design.getId());

		assertDoesNotThrow(() -> service.like(customer.getId(), design.getId()));

		assertEquals(1, designLikes.count());
	}

	// 승인되지 않은 샵의 디자인은 공개되지 않은 디자인으로 보고 좋아요하지 않는지 확인한다.
	@ParameterizedTest
	@EnumSource(value = ShopApprovalStatus.class, names = {"PENDING", "NEEDS_REVISION", "REJECTED"})
	void rejectsDesignOfUnapprovedShop(ShopApprovalStatus approvalStatus) {
		User customer = user("customer");
		Design design = design(shop(approvalStatus));

		CustomException exception = assertThrows(CustomException.class,
			() -> service.like(customer.getId(), design.getId()));

		assertEquals(DesignErrorCode.DESIGN_NOT_FOUND, exception.getErrorCode());
		assertEquals(0, designLikes.count());
	}

	// 존재하지 않는 디자인에 좋아요하면 디자인 없음 오류를 반환하는지 확인한다.
	@Test
	void rejectsMissingDesign() {
		User customer = user("customer");

		CustomException exception = assertThrows(CustomException.class,
			() -> service.like(customer.getId(), Long.MAX_VALUE));

		assertEquals(DesignErrorCode.DESIGN_NOT_FOUND, exception.getErrorCode());
		assertEquals(0, designLikes.count());
	}

	// 좋아요 취소가 요청한 사용자의 해당 디자인 좋아요만 지우고 다른 좋아요는 남기는지 확인한다.
	@Test
	void unlikeRemovesOnlyThatLike() {
		User customer = user("customer");
		User another = user("another");
		Shop shop = shop(ShopApprovalStatus.APPROVED);
		Design design = design(shop);
		Design otherDesign = design(shop);
		service.like(customer.getId(), design.getId());
		service.like(customer.getId(), otherDesign.getId());
		service.like(another.getId(), design.getId());

		service.unlike(customer.getId(), design.getId());

		assertFalse(designLikes.existsByUser_IdAndDesign_Id(customer.getId(), design.getId()));
		assertTrue(designLikes.existsByUser_IdAndDesign_Id(customer.getId(), otherDesign.getId()));
		assertTrue(designLikes.existsByUser_IdAndDesign_Id(another.getId(), design.getId()));
	}

	// 좋아요하지 않은 디자인의 좋아요를 취소해도 오류 없이 성공하는지 확인한다.
	@Test
	void unlikeWithoutLikeSucceeds() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));

		assertDoesNotThrow(() -> service.unlike(customer.getId(), design.getId()));
	}

	// 조회 API의 좋아요 여부와 좋아요 수가 현재 행만 반영하는지 확인한다.
	@Test
	void findsCurrentLikesAndCounts() {
		User customer = user("customer");
		User another = user("another");
		Shop shop = shop(ShopApprovalStatus.APPROVED);
		Design liked = design(shop);
		Design unliked = design(shop);
		Design likedByAnother = design(shop);
		service.like(customer.getId(), liked.getId());
		service.like(another.getId(), liked.getId());
		service.like(customer.getId(), unliked.getId());
		service.unlike(customer.getId(), unliked.getId());
		service.like(another.getId(), likedByAnother.getId());

		List<Long> likedIds = designLikes.findLikedDesignIds(customer.getId(),
			List.of(liked.getId(), unliked.getId(), likedByAnother.getId()));

		assertEquals(List.of(liked.getId()), likedIds);
		assertEquals(2, designLikes.countByDesign_Id(liked.getId()));
		assertEquals(0, designLikes.countByDesign_Id(unliked.getId()));
	}

	// 탈퇴한 회원은 이미 인증을 통과한 요청이어도 좋아요를 저장하지 않는지 확인한다.
	@Test
	void rejectsWithdrawnUser() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));
		transactionTemplate.executeWithoutResult(status -> entityManager
			.createQuery("update User u set u.deletedAt = :now where u.id = :id")
			.setParameter("now", LocalDateTime.now())
			.setParameter("id", customer.getId())
			.executeUpdate());

		AuthException exception = assertThrows(AuthException.class,
			() -> service.like(customer.getId(), design.getId()));

		assertEquals(AuthErrorCode.USER_NOT_FOUND, exception.getErrorCode());
		assertEquals(0, designLikes.count());
	}

	// 상세 조회가 REPEATABLE READ 트랜잭션에서 좋아요 수와 좋아요 여부를 함께 읽는지 확인한다.
	@Test
	void detailReadsLikeCountAndLikedTogether() {
		User customer = user("customer");
		Design design = design(shop(ShopApprovalStatus.APPROVED));
		service.like(customer.getId(), design.getId());
		service.like(user("another").getId(), design.getId());

		DesignDetailResponse detail = designService.getDetail(customer.getId(), design.getId());
		DesignDetailResponse anonymous = designService.getDetail(null, design.getId());

		assertEquals(2, detail.likeCount());
		assertTrue(detail.isLiked());
		assertEquals(2, anonymous.likeCount());
		assertFalse(anonymous.isLiked());
	}

	private User user(String providerId) {
		return transactionTemplate.execute(status -> {
			User user = User.builder().authProvider(AuthProvider.KAKAO).providerUserId(providerId).build();
			entityManager.persist(user);
			return user;
		});
	}

	private Shop shop(ShopApprovalStatus approvalStatus) {
		return shops.saveAndFlush(Shop.builder().user(user("owner-" + UUID.randomUUID()))
			.shopName("민서네일").shopAddress("서울특별시 마포구 양화로 123").approvalStatus(approvalStatus).build());
	}

	private Design design(Shop shop) {
		return designs.saveAndFlush(Design.builder().shop(shop).name("핑크 시럽")
			.designImageUrl("designs/1/" + UUID.randomUUID() + ".jpg").imageWidth(300).imageHeight(400).build());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	// 리뷰(ShopReview)가 예약을 참조하므로 예약과 견적 엔티티도 함께 등록한다.
	@EntityScan(basePackageClasses = {Shop.class, User.class, Reservation.class, Estimate.class, Design.class})
	@EnableJpaRepositories(basePackageClasses = {ShopRepository.class, DesignRepository.class, UserRepository.class})
	@Import({DesignLikeService.class, DesignService.class, DesignSearchRepository.class, JpaAuditingConfig.class})
	static class PersistenceConfig {
	}
}
