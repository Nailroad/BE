package nailroad.domain.design.enums;

/** 해시태그 구분. 해시태그가 아닌 필터 항목에는 쓰지 않는다. */
public enum HashtagGroup {
	/** 분위기·콘셉트 */
	MOOD("분위기"),
	/** 무늬·모티브 */
	PATTERN("무늬"),
	/** 세부 표현·마감 */
	FINISH("디테일"),
	/** 상황·용도 */
	OCCASION("상황"),
	/** 퍼스널컬러 */
	PERSONAL_COLOR("퍼스널컬러"),
	/** 시즌. 해당 시기에만 노출한다. */
	SEASON("시즌");

	/** 필터 화면에서 해시태그 묶음 제목으로 보여주는 이름 */
	private final String label;

	HashtagGroup(String label) {
		this.label = label;
	}

	public String getLabel() {
		return label;
	}
}
