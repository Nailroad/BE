package nailroad.domain.design.repository;

import nailroad.domain.design.entity.DesignLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface DesignLikeRepository extends JpaRepository<DesignLike, Long> {
    List<DesignLike> findByUser_IdAndDesign_IdInAndLikedTrue(Long userId, Collection<Long> designIds);

    @Modifying
    @Query("DELETE FROM DesignLike designLike WHERE designLike.user.id = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
