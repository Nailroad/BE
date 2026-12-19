package nailroad.domain.design.enums;

/** 해시태그 구분. 해시태그가 아닌 필터 항목에는 쓰지 않는다. */
public enum HashtagGroup {
	/** 분위기·콘셉트 */
	MOOD,
	/** 무늬·모티브 */
	PATTERN,
	/** 세부 표현·마감 */
	FINISH,
	/** 상황·용도 */
	OCCASION,
	/** 퍼스널컬러 */
	PERSONAL_COLOR,
	/** 시즌. 해당 시기에만 노출한다. */
	SEASON
}
