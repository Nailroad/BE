package nailroad.domain.event.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nailroad.domain.event.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long> {

	/** 고객에게 보여주는 조건. 공개 상태이고 오늘이 노출 기간 안이다. 시작일과 종료일도 포함한다. */
	String SHOWN = "event.visible = true AND :today BETWEEN event.startDate AND event.endDate";

	/** 모든 배너를 노출 순서대로, 순서가 같으면 최근 등록순으로 조회한다. */
	List<Event> findAllByOrderByDisplayOrderAscIdDesc();

	/** 공개하거나 숨긴 배너만 노출 순서대로, 순서가 같으면 최근 등록순으로 조회한다. */
	List<Event> findAllByVisibleOrderByDisplayOrderAscIdDesc(Boolean visible);

	/** 고객에게 보여줄 배너를 노출 순서대로, 순서가 같으면 최근 등록순으로 조회한다. */
	@Query("SELECT event FROM Event event WHERE " + SHOWN + " ORDER BY event.displayOrder, event.id DESC")
	List<Event> findAllShown(@Param("today") LocalDate today);

	/** 고객에게 보여줄 수 있는 이벤트이면 조회한다. */
	@Query("SELECT event FROM Event event WHERE event.id = :eventId AND " + SHOWN)
	Optional<Event> findShown(@Param("eventId") Long eventId, @Param("today") LocalDate today);

	/** 샵을 삭제할 때 배너의 샵 연결을 끊는다. 배너를 누르면 샵 상세 대신 이벤트 상세로 이동한다. */
	@Modifying
	@Query("UPDATE Event event SET event.shop = NULL WHERE event.shop.id = :shopId")
	void unlinkShop(@Param("shopId") Long shopId);
}
