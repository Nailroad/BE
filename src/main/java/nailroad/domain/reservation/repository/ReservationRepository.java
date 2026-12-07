package nailroad.domain.reservation.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import nailroad.domain.reservation.entity.Reservation;
import nailroad.domain.reservation.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

	/** 진행 중인 상태이거나, 확정된 상태인데 아직 방문이 끝나지 않은 예약이 있는지 확인한다. */
	@Query("""
		SELECT COUNT(reservation) > 0
		FROM Reservation reservation
		WHERE reservation.user.id = :userId
		  AND (reservation.status IN :inProgressStatuses
		    OR (reservation.status IN :scheduledStatuses AND reservation.estimateSchedule.endsAt > :now))
		""")
	boolean existsActiveByUserId(@Param("userId") Long userId,
		@Param("inProgressStatuses") Collection<ReservationStatus> inProgressStatuses,
		@Param("scheduledStatuses") Collection<ReservationStatus> scheduledStatuses,
		@Param("now") LocalDateTime now);
}
