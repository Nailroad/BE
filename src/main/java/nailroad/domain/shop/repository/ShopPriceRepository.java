package nailroad.domain.shop.repository;

import java.util.List;
import nailroad.domain.shop.entity.ShopPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopPriceRepository extends JpaRepository<ShopPrice, Long> {

	List<ShopPrice> findAllByShop_IdOrderByIdAsc(Long shopId);

	boolean existsByShop_Id(Long shopId);

	@Modifying(flushAutomatically = true)
	@Query("delete from ShopPrice p where p.shop.id = :shopId")
	void deleteAllByShopId(@Param("shopId") Long shopId);
}
