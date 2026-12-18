-- 사장님 견적 응답(견적 전달·시술 불가)용 컬럼. 모든 DB에 적용한다. 여러 번 실행해도 안전하다.

-- 예약 가능 일정의 시간 방식. 시간 무관(ANY)이면 그날 영업시간 전체가 starts_at~ends_at에 들어간다.
-- 기존 일정은 시간 지정으로 본다.
ALTER TABLE estimate_schedule ADD COLUMN IF NOT EXISTS time_type VARCHAR(255);
UPDATE estimate_schedule SET time_type = 'RANGE' WHERE time_type IS NULL;

-- 시술 불가 사유 (최대 20자)
ALTER TABLE estimate_response ADD COLUMN IF NOT EXISTS decline_reason VARCHAR(20);
