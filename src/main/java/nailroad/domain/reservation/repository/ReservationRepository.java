package nailroad.domain.reservation.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	/** 진행 중인 상태이거나, 확정된 상태인데 아직 시술(방문)이 끝나지 않은 예약이 있는지 확인한다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.user.id = :userId
		  AND (reservation.status IN :inProgressStatuses
		    OR (reservation.status IN :scheduledStatuses AND reservation.endsAt > :now))
		""")
	boolean existsActiveByUserId(@Param("userId") Long userId,
		@Param("inProgressStatuses") Collection<ReservationStatus> inProgressStatuses,
		@Param("scheduledStatuses") Collection<ReservationStatus> scheduledStatuses,
		@Param("now") LocalDateTime now);

	/** 이 디자이너에게 해당 상태이면서 [startsAt, endsAt)와 시간이 겹치는 예약이 있는지 확인한다. 맞닿기만 하면 겹치지 않는다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.estimateSchedule.designer.id = :designerId
		  AND reservation.status IN :statuses
		  AND reservation.startsAt < :endsAt
		  AND reservation.endsAt > :startsAt
		""")
	boolean existsOverlappingByDesignerId(@Param("designerId") Long designerId,
		@Param("statuses") Collection<ReservationStatus> statuses,
		@Param("startsAt") LocalDateTime startsAt,
		@Param("endsAt") LocalDateTime endsAt);

	/** 이 견적 응답의 일정으로 신청한 예약 중 해당 상태인 예약이 있는지 확인한다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.estimateSchedule.estimateResponse.id = :estimateResponseId
		  AND reservation.status = :status
		""")
	boolean existsByEstimateResponseIdAndStatus(@Param("estimateResponseId") Long estimateResponseId,
		@Param("status") ReservationStatus status);
}
