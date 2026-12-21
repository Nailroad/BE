package nailroad.domain.magazine.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import nailroad.global.common.BaseCreatedEntity;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@Table(name = "magazine")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Magazine extends BaseCreatedEntity {

	public static final int MAX_IMAGES = 10;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "magazine_id")
	private Long id;

	@Column(name = "title", nullable = false, length = 100)
	private String title;

	@Column(name = "content", nullable = false, columnDefinition = "TEXT")
	private String content;

	/** 사진 S3 키. 보여줄 순서대로 저장하고, 첫 번째가 대표 이미지다. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "image_keys", nullable = false)
	private List<String> imageKeys;

	/** 공개 여부. 등록하면 바로 공개한다. */
	@Column(name = "visible", nullable = false)
	private boolean visible = true;

	public Magazine(String title, String content, List<String> imageKeys) {
		update(title, content, imageKeys, null);
	}

	/** 보낸 항목만 바꾸고, null인 항목은 기존 값을 유지한다. 사진은 보낸 목록으로 통째로 바꾼다. */
	public void update(String title, String content, List<String> imageKeys, Boolean visible) {
		if (title != null) {
			this.title = title.strip();
		}
		if (content != null) {
			this.content = content.strip();
		}
		if (imageKeys != null) {
			this.imageKeys = List.copyOf(imageKeys);
		}
		if (visible != null) {
			this.visible = visible;
		}
	}
}
