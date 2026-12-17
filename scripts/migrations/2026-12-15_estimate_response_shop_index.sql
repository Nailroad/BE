-- 사장님 견적 목록(샵별 최신순 커서 조회)용 인덱스.
-- ddl-auto는 인덱스를 만들지 않으므로 모든 DB에 수동으로 적용한다. 여러 번 실행해도 안전하다.
CREATE INDEX IF NOT EXISTS idx_estimate_response_shop_id_desc
    ON estimate_response (shop_id, estimate_response_id DESC);
