-- 견적 요청에 출처 디자인과 여러 샵 요청 반경을 저장한다.
-- ddl-auto=update 환경에서는 컬럼이 자동으로 추가되므로, 수동 관리하는 DB에만 적용한다. 여러 번 실행해도 안전하다.
ALTER TABLE estimate ADD COLUMN IF NOT EXISTS design_id BIGINT;
ALTER TABLE estimate ADD COLUMN IF NOT EXISTS radius_km INTEGER;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_estimate_design'
    ) THEN
        ALTER TABLE estimate
            ADD CONSTRAINT fk_estimate_design FOREIGN KEY (design_id) REFERENCES design (design_id);
    END IF;
END $$;
