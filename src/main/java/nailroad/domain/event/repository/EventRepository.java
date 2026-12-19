package nailroad.domain.event.repository;

import java.util.List;
import nailroad.domain.event.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {

	/** 모든 배너를 노출 순서대로, 순서가 같으면 최근 등록순으로 조회한다. */
	List<Event> findAllByOrderByDisplayOrderAscIdDesc();

	/** 공개하거나 숨긴 배너만 노출 순서대로, 순서가 같으면 최근 등록순으로 조회한다. */
	List<Event> findAllByVisibleOrderByDisplayOrderAscIdDesc(Boolean visible);
}
