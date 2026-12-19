package nailroad.domain.design.enums;

/** 디자인에 필터 항목을 붙인 주체 */
public enum FilterSource {
	/** AI 자동 분류 */
	AI,
	/** 관리자가 AI 검수에서 지정하거나 고침. 기존 데이터를 옮길 때도 사람이 붙인 태그라 이 값을 쓴다. */
	ADMIN
}
