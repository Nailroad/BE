package nailroad.domain.design.enums;

/** 디자인 분류 필터의 종류. 디자인 하나는 종류마다 항목을 하나 이상 가진다. */
public enum FilterType {
	/** 시술 방식·표현 효과·중심 아트를 포함한 대표 디자인 유형 */
	STYLE,
	/** 손톱의 외곽 형태 */
	SHAPE,
	/** 디자인 전체에서 메인으로 쓰인 색 1개. 메인 색이 없으면 혼합 */
	COLOR,
	/** 무늬·마감·분위기·계절·상황 등 세부 특징 */
	HASHTAG
}
