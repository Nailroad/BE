-- 리뷰 작성(#34)용 컬럼. 모든 DB에 적용한다. 여러 번 실행해도 안전하다.

-- 리뷰를 쓴 예약. 예약 하나에 리뷰 하나만 쓸 수 있다. 기존 리뷰는 예약과 연결되지 않아 비어 있다.
ALTER TABLE shop_review ADD COLUMN IF NOT EXISTS reservation_id BIGINT;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uk_shop_review_reservation_id') THEN
        ALTER TABLE shop_review
            ADD CONSTRAINT uk_shop_review_reservation_id UNIQUE (reservation_id);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_shop_review_reservation_id') THEN
        ALTER TABLE shop_review
            ADD CONSTRAINT fk_shop_review_reservation_id
                FOREIGN KEY (reservation_id) REFERENCES reservation (reservation_id);
    END IF;
END $$;

-- 리뷰 사진 여러 장(최대 5장). 기존 한 장짜리 review_image_url은 새 컬럼으로 옮긴다.
ALTER TABLE shop_review ADD COLUMN IF NOT EXISTS review_images VARCHAR(1024)[];
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name = 'shop_review' AND column_name = 'review_image_url') THEN
        UPDATE shop_review
        SET review_images = ARRAY[review_image_url]::VARCHAR(1024)[]
        WHERE review_images IS NULL AND review_image_url IS NOT NULL;
    END IF;
END $$;

-- 작성 시각. 기존 리뷰는 알 수 없어 마이그레이션 시각으로 채운다.
ALTER TABLE shop_review ADD COLUMN IF NOT EXISTS created_at TIMESTAMP;
UPDATE shop_review SET created_at = NOW() WHERE created_at IS NULL;
