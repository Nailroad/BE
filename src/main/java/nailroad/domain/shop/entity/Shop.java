package nailroad.domain.shop.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.domain.shop.enums.ShopEventDiscountType;
import nailroad.domain.shop.enums.ShopFacility;
import nailroad.domain.shop.enums.ShopStatus;
import nailroad.domain.user.entity.User;
import nailroad.global.common.BaseEntity;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@Table(name = "shop")
@AttributeOverride(name = "createdAt", column = @Column(name = "create_at", nullable = false, updatable = false))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Shop extends BaseEntity {

	/** 예약금을 사장님께 송금할 때 받는 수수료(원). 초기 입점샵은 받지 않는다. */
	private static final int PAYOUT_FEE = 100;
	/** 이벤트 이름에 있으면 첫 방문 할인으로 보는 단어. 띄어쓰기는 무시하고 비교한다. */
	private static final List<String> FIRST_VISIT_KEYWORDS = List.of("첫방문", "신규고객", "첫예약");

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "shop_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "shop_name")
	private String shopName;

	@JsonIgnore
	@Column(name = "shop_owner_phone", length = 20, updatable = false)
	private String shopOwnerPhone;

	@Column(name = "shop_phone", length = 20)
	private String shopPhone;

	/** 운영팀이 예약금을 사장님께 송금할 계좌. 샵 등록 신청 때 받는다. */
	@Column(name = "bank_name", length = 50)
	private String bankName;

	@Column(name = "account_number", length = 20)
	private String accountNumber;

	@Column(name = "account_holder", length = 30)
	private String accountHolder;

	@Column(name = "reject_reason", length = 100)
	private String rejectReason;

	@Column(name = "shop_address")
	private String shopAddress;

	@Column(name = "detail_address")
	private String detailAddress;

	@Column(name = "longitude", precision = 10, scale = 7)
	private BigDecimal longitude;

	@Column(name = "latitude", precision = 10, scale = 7)
	private BigDecimal latitude;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "business_hour", columnDefinition = "jsonb")
	private Map<DayOfWeek, DayHours> businessHour;

	@Enumerated(EnumType.STRING)
	@Column(name = "approval_status")
	private ShopApprovalStatus approvalStatus;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "shop_image", length = 1024)
	private List<String> shopImage;

	@Enumerated(EnumType.STRING)
	@Column(name = "status")
	private ShopStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "facility")
	private List<ShopFacility> facility;

	@Column(name = "location")
	private String location;

	@Column(name = "introduction", length = 200)
	private String introduction;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "events", columnDefinition = "jsonb")
	private List<ShopEvent> events;

	/** 초기 입점샵이면 운영팀이 예약금을 송금할 때 수수료를 빼지 않는다. 바꿀 API는 없고 DB에서 직접 정한다. */
	@ColumnDefault("false")
	@Column(name = "early_partner", nullable = false)
	private boolean earlyPartner;

	/** 삭제한 시각. 지난 견적과 예약, 리뷰가 참조하므로 행은 지우지 않는다. */
	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@Builder
	public Shop(
		User user,
		String shopName,
		String shopOwnerPhone,
		String shopPhone,
		String bankName,
		String accountNumber,
		String accountHolder,
		String shopAddress,
		String detailAddress,
		BigDecimal longitude,
		BigDecimal latitude,
		Map<DayOfWeek, DayHours> businessHour,
		ShopApprovalStatus approvalStatus,
		List<String> shopImage,
		ShopStatus status,
		List<ShopFacility> facility,
		String location
	) {
		this.user = user;
		this.shopName = shopName;
		this.shopOwnerPhone = shopOwnerPhone;
		this.shopPhone = shopPhone;
		this.bankName = bankName;
		this.accountNumber = accountNumber;
		this.accountHolder = accountHolder;
		this.shopAddress = shopAddress;
		this.detailAddress = detailAddress;
		this.longitude = longitude;
		this.latitude = latitude;
		this.businessHour = businessHour;
		this.approvalStatus = approvalStatus;
		this.shopImage = shopImage;
		this.status = status;
		this.facility = facility;
		this.location = location;
	}

	public int payoutFee() {
		return earlyPartner ? 0 : PAYOUT_FEE;
	}

	public void approve() {
		this.approvalStatus = ShopApprovalStatus.APPROVED;
	}

	public void reject(String reason) {
		this.approvalStatus = ShopApprovalStatus.REJECTED;
		this.rejectReason = reason;
	}

	public void delete(LocalDateTime deletedAt) {
		this.deletedAt = deletedAt;
	}

	public void updateBasicInfo(
		String shopPhone, Map<DayOfWeek, DayHours> businessHours, ShopStatus status,
		List<ShopFacility> facilities, List<String> imageKeys, String introduction, List<ShopEvent> events
	) {
		if (shopPhone != null) {
			this.shopPhone = shopPhone;
		}
		if (introduction != null) {
			this.introduction = introduction;
		}
		if (events != null) {
			this.events = List.copyOf(events);
		}
		if (businessHours != null) {
			this.businessHour = Map.copyOf(businessHours);
		}
		if (status != null) {
			this.status = status;
		}
		if (facilities != null) {
			this.facility = List.copyOf(facilities);
		}
		if (imageKeys != null) {
			this.shopImage = List.copyOf(imageKeys);
		}
	}

	public Map<DayOfWeek, DayHours> getBusinessHour() {
		return businessHour == null ? Map.of() : Map.copyOf(businessHour);
	}

	public List<String> getShopImage() {
		return shopImage == null ? List.of() : List.copyOf(shopImage);
	}

	public List<ShopFacility> getFacility() {
		return facility == null ? List.of() : List.copyOf(facility);
	}

	public List<ShopEvent> getEvents() {
		return events == null ? List.of() : List.copyOf(events);
	}

	/** 첫 방문 할인을 적용한 가격. 할인이 여러 개면 가장 저렴한 가격이고, 없으면 null이다. */
	public Integer firstVisitPrice(int price) {
		return getEvents().stream()
			.filter(event -> FIRST_VISIT_KEYWORDS.stream().anyMatch(event.name().replace(" ", "")::contains))
			.map(event -> event.discountType() == ShopEventDiscountType.PERCENT
				? price * (100 - event.discountValue()) / 100
				: Math.max(price - event.discountValue(), 0))
			.min(Comparator.naturalOrder())
			.orElse(null);
	}

	public record DayHours(
		@NotNull Boolean closed,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime opensAt,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm") LocalTime closesAt
	) {
		@JsonIgnore
		@AssertTrue(message = "영업일에는 시작 / 종료 시간을 입력하고 휴무일에는 시간을 비워 주세요.")
		public boolean isTimeRangeValid() {
			if (closed == null) {
				return true;
			}
			return closed ? opensAt == null && closesAt == null : opensAt != null && closesAt != null;
		}
	}

	public record ShopEvent(
		@NotBlank @Size(max = 255) String name,
		@NotNull ShopEventDiscountType discountType,
		@NotNull @Positive Integer discountValue,
		@Size(max = 50) String description
	) {
		@JsonIgnore
		@AssertTrue(message = "퍼센트 할인은 1~100 사이로 입력해 주세요.")
		public boolean isDiscountValueValid() {
			if (discountType != ShopEventDiscountType.PERCENT || discountValue == null) {
				return true;
			}
			return discountValue <= 100;
		}
	}
}
