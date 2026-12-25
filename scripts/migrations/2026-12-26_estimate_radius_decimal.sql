-- 여러 샵 견적 요청 반경이 1/3/5km에서 0.5/1/1.5km로 바뀌어, 소수를 저장할 수 있게 컬럼 타입을 바꾼다. (#116)
-- ddl-auto=update는 기존 컬럼의 타입을 바꾸지 않으므로, 로컬을 포함한 모든 기존 DB에 새 버전 배포 전에 적용한다.
-- 적용하지 않으면 0.5, 1.5가 정수로 반올림되어 저장된다. 기존 값(1, 3, 5)은 그대로 유지되며, 여러 번 실행해도 안전하다.
ALTER TABLE estimate ALTER COLUMN radius_km TYPE DOUBLE PRECISION;
