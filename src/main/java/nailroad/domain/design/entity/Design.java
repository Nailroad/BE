package nailroad.domain.design.entity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.domain.shop.entity.Shop;

@Getter
@Entity
@Table(name = "design")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Design {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "design_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_id", nullable = false)
	private Shop shop;

	@Column(name = "name")
	private String name;

	@Column(name = "design_image_url")
	private String designImageUrl;

	@Column(name = "image_width")
	private Integer imageWidth;

	@Column(name = "image_height")
	private Integer imageHeight;

	@Builder
	public Design(
		Shop shop,
		String name,
		String designImageUrl,
		Integer imageWidth,
		Integer imageHeight
	) {
		this.shop = shop;
		this.name = name;
		this.designImageUrl = designImageUrl;
		this.imageWidth = imageWidth;
		this.imageHeight = imageHeight;
	}
}
