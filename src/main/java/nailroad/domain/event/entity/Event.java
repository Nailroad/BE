package nailroad.domain.event.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.shop.entity.Shop;
import org.hibernate.annotations.DynamicUpdate;

/** 홈 상단 배너와, 배너를 눌렀을 때 보여줄 이벤트 */
@Getter
@Entity
@DynamicUpdate
@Table(name = "event")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Event {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "event_id")
	private Long id;

	/** 배너를 눌렀을 때 이동할 샵. 없으면 이벤트 상세를 보여준다. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "shop_id")
	private Shop shop;

	@Column(name = "title", nullable = false, length = 100)
	private String title;

	@Column(name = "content", nullable = false, columnDefinition = "TEXT")
	private String content;

	@Column(name = "event_image_url", nullable = false)
	private String eventImageUrl;

	/** 노출 시작일. 이날부터 보여준다. */
	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	/** 노출 종료일. 이날까지 보여준다. */
	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	/** 노출 순서. 작은 값부터 보여준다. */
	@Column(name = "display_order", nullable = false)
	private Integer displayOrder;

	/** 공개 여부. false면 노출 기간이어도 숨긴다. */
	@Column(name = "visible", nullable = false)
	private Boolean visible;

	@Builder
	public Event(String title, String content, String eventImageUrl, LocalDate startDate, LocalDate endDate,
		Integer displayOrder, Boolean visible, Shop shop) {
		update(title, content, eventImageUrl, startDate, endDate, displayOrder, visible);
		this.shop = shop;
	}

	public Long getShopId() {
		return shop == null ? null : shop.getId();
	}

	/** 이동할 샵을 바꾼다. null이면 연결을 끊어 이벤트 상세를 보여준다. */
	public void changeShop(Shop shop) {
		this.shop = shop;
	}

	/** 보낸 항목만 바꾸고, null인 항목은 기존 값을 유지한다. */
	public void update(String title, String content, String eventImageUrl, LocalDate startDate, LocalDate endDate,
		Integer displayOrder, Boolean visible) {
		if (title != null) {
			this.title = title.strip();
		}
		if (content != null) {
			this.content = content.strip();
		}
		if (eventImageUrl != null) {
			this.eventImageUrl = eventImageUrl;
		}
		if (startDate != null) {
			this.startDate = startDate;
		}
		if (endDate != null) {
			this.endDate = endDate;
		}
		if (displayOrder != null) {
			this.displayOrder = displayOrder;
		}
		if (visible != null) {
			this.visible = visible;
		}
	}
}
