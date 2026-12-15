package nailroad.domain.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@Table(name = "designer")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Designer {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "designer_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_id", nullable = false)
	private Shop shop;

	@Column(name = "name", nullable = false)
	private String name;

	@Column(name = "profile_image_url")
	private String profileImageUrl;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "specialties")
	private List<String> specialties;

	@Builder
	public Designer(Shop shop, String name, String profileImageUrl, String description, List<String> specialties) {
		this.shop = shop;
		this.name = name;
		this.profileImageUrl = profileImageUrl;
		this.description = description;
		this.specialties = specialties == null ? null : List.copyOf(specialties);
	}

	public void updateProfile(String name, String profileImageUrl, String description, List<String> specialties) {
		if (name != null) {
			this.name = name;
		}
		if (profileImageUrl != null) {
			this.profileImageUrl = profileImageUrl;
		}
		if (description != null) {
			this.description = description;
		}
		if (specialties != null) {
			this.specialties = List.copyOf(specialties);
		}
	}

	public List<String> getSpecialties() {
		return specialties == null ? List.of() : List.copyOf(specialties);
	}
}
