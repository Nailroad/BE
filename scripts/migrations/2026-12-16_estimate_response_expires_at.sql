-- 견적 응답별 만료 시각. 샵당 활성 요청 수(PENDING / PROPOSED)를 이 시각으로 센다.
-- ddl-auto=update 환경에서도 컬럼만 생기고 기존 행은 비어 있으므로, 모든 DB에 적용한다. 여러 번 실행해도 안전하다.
ALTER TABLE estimate_response ADD COLUMN IF NOT EXISTS expires_at TIMESTAMP;

-- 기존 응답: 요청 만료 시각을 그대로 쓴다.
-- 사장님 견적서(PROPOSED)는 답변 후 24시간으로 채운다.
-- (마지막 희망 날짜 00:00 상한은 빠져 있지만, 답변 API 전이라 PROPOSED 행은 없을 것으로 보고 단순하게 채운다.)
UPDATE estimate_response r
SET expires_at = CASE
        WHEN r.status = 'PROPOSED' AND r.responsed_at IS NOT NULL
            THEN r.responsed_at + INTERVAL '24 hours'
        ELSE e.expires_at
    END
FROM estimate e
WHERE e.estimate_id = r.estimate_id
  AND r.expires_at IS NULL;
