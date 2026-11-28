package nailroad.domain.estimate.repository;

import nailroad.domain.estimate.entity.EstimateResponse;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateResponseRepository extends JpaRepository<EstimateResponse, Long> {
}
