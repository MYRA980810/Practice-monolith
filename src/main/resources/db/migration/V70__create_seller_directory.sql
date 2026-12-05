-- Module: seller
-- Read-model behind the buyer-facing seller directory. Each owning module writes only its own
-- columns through SellerDirectoryApi: identity (auth), live_id (live), rating (review).
-- live_id has no FK to lives (like store_live_status.live_id in V55): the read-model must not block
-- or be blocked by live lifecycle writes.

CREATE TABLE seller_directory (
    seller_id         UUID          PRIMARY KEY REFERENCES users(id),
    display_name      VARCHAR(201),
    avatar_url        VARCHAR(512),
    search_text       TEXT          NOT NULL DEFAULT '',
    eligible          BOOLEAN       NOT NULL DEFAULT FALSE,
    seller_created_at TIMESTAMPTZ,
    live_id           UUID,
    average_rating    NUMERIC(6,4),
    review_count      BIGINT        NOT NULL DEFAULT 0,
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- Serves the listing order: live first, rating desc (unrated last), review count, newest, id.
CREATE INDEX idx_seller_directory_listing
    ON seller_directory (
        (live_id IS NOT NULL) DESC,
        average_rating DESC NULLS LAST,
        review_count DESC,
        seller_created_at DESC,
        seller_id DESC)
    WHERE eligible;

-- Backfill from the owners' tables. Idempotent: it rewrites every owner's column from the source of
-- truth, so it can be re-run to repair drift. search_text mirrors SellerSearchText for Latin names
-- (accents removed, lower case, whitespace collapsed); display_name mirrors the auth display-name
-- rule (alias if not blank, else the non-blank first + last name). V70MigrationBackfillTest
-- re-runs this exact block, so keep the markers.
-- BEGIN reusable backfill
INSERT INTO seller_directory (seller_id, display_name, avatar_url, search_text, eligible,
                              seller_created_at, live_id, average_rating, review_count, updated_at)
SELECT u.id,
       CASE WHEN btrim(u.alias) <> '' THEN u.alias
            ELSE NULLIF(concat_ws(' ', NULLIF(btrim(u.first_name), ''), NULLIF(btrim(u.last_name), '')), '')
       END,
       u.avatar_url,
       lower(translate(
           btrim(regexp_replace(
               concat_ws(' ', NULLIF(btrim(u.alias), ''), NULLIF(btrim(u.first_name), ''), NULLIF(btrim(u.last_name), '')),
               '\s+', ' ', 'g')),
           'áàäâãéèëêíìïîóòöôõúùüûñçÁÀÄÂÃÉÈËÊÍÌÏÎÓÒÖÔÕÚÙÜÛÑÇ',
           'aaaaaeeeeiiiiooooouuuuncaaaaaeeeeiiiiooooouuuunc')),
       (u.is_active AND u.profile_complete),
       u.created_at,
       l.id,
       r.average_rating,
       COALESCE(r.review_count, 0),
       now()
FROM users u
LEFT JOIN (
    SELECT seller_id, AVG(ranking_impact_score) AS average_rating, COUNT(*) AS review_count
    FROM reviews
    GROUP BY seller_id
) r ON r.seller_id = u.id
LEFT JOIN (
    SELECT DISTINCT ON (seller_id) seller_id, id
    FROM lives
    WHERE status IN ('LIVE', 'RECONNECTING')
    ORDER BY seller_id, started_at DESC NULLS LAST, id DESC
) l ON l.seller_id = u.id
WHERE u.role = 'SELLER'
ON CONFLICT (seller_id) DO UPDATE SET
    display_name      = EXCLUDED.display_name,
    avatar_url        = EXCLUDED.avatar_url,
    search_text       = EXCLUDED.search_text,
    eligible          = EXCLUDED.eligible,
    seller_created_at = EXCLUDED.seller_created_at,
    live_id           = EXCLUDED.live_id,
    average_rating    = EXCLUDED.average_rating,
    review_count      = EXCLUDED.review_count,
    updated_at        = EXCLUDED.updated_at;
-- END reusable backfill
