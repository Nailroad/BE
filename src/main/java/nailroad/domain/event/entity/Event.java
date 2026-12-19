package nailroad.domain.event.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.event.enums.EventType;

/** 홈 상단 배너와, 배너를 눌렀을 때 보여줄 이벤트 */
@Getter
@Entity
@Table(name = "event")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Event {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "event_id")
	private Long id;

	/** 배너를 눌렀을 때 이동할 화면을 정하면 쓴다. 아직 입력받지 않는다. */
	@Enumerated(EnumType.STRING)
	@Column(name = "event_type")
	private EventType eventType;

	@Column(name = "target_id")
	private Long targetId;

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
		Integer displayOrder, Boolean visible) {
		update(title, content, eventImageUrl, startDate, endDate, displayOrder, visible);
	}

	public void update(String title, String content, String eventImageUrl, LocalDate startDate, LocalDate endDate,
		Integer displayOrder, Boolean visible) {
		this.title = title;
		this.content = content;
		this.eventImageUrl = eventImageUrl;
		this.startDate = startDate;
		this.endDate = endDate;
		this.displayOrder = displayOrder;
		this.visible = visible;
	}
}
