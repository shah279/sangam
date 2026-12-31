-- Sangam schema (Postgres / Supabase). Safe to run repeatedly.

CREATE TABLE IF NOT EXISTS channels (
    channel_id          TEXT PRIMARY KEY,
    name                TEXT NOT NULL,
    handle              TEXT,
    platform            TEXT NOT NULL DEFAULT 'youtube',
    source_type         TEXT,            -- research | educator | opinion (your tag)
    is_sebi_registered  BOOLEAN,
    active              BOOLEAN NOT NULL DEFAULT true
);

CREATE TABLE IF NOT EXISTS videos (
    video_id           TEXT PRIMARY KEY,
    channel_id         TEXT NOT NULL REFERENCES channels(channel_id),
    title              TEXT,
    description        TEXT,
    url                TEXT,
    published_at       TIMESTAMPTZ,
    is_short           BOOLEAN DEFAULT FALSE,
    fetched_at         TIMESTAMPTZ DEFAULT now(),
    transcript_status  TEXT DEFAULT 'pending',   -- pending | retry | done | unavailable | error
    transcript_source  TEXT,                      -- captions | whisper (later)
    transcript_text    TEXT,
    transcript_attempts INT NOT NULL DEFAULT 0,
    transcript_last_error TEXT,
    transcript_next_retry_at TIMESTAMPTZ,
    summary            TEXT,                      -- filled by extraction slice
    extract_status     TEXT DEFAULT 'pending',    -- pending | retry | done | skipped | error
    extract_attempts   INT NOT NULL DEFAULT 0,
    extract_last_error TEXT,
    extract_next_retry_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS mentions (
    id               BIGSERIAL PRIMARY KEY,
    video_id         TEXT NOT NULL REFERENCES videos(video_id),
    raw_mention      TEXT,
    resolved_symbol  TEXT,
    instrument_type  TEXT,             -- stock | mutual_fund | sector
    action           TEXT,             -- buy | sell | hold | wait_for_dip | radar | future_opportunity | neutral
    confidence       REAL,
    evidence         TEXT,
    created_at       TIMESTAMPTZ DEFAULT now()
);

CREATE TABLE IF NOT EXISTS runs (
    id            BIGSERIAL PRIMARY KEY,
    run_key       TEXT NOT NULL DEFAULT md5(random()::text || clock_timestamp()::text) UNIQUE,
    started_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at   TIMESTAMPTZ,
    status        TEXT NOT NULL DEFAULT 'running', -- running | success | partial | failed
    new_videos    INT NOT NULL DEFAULT 0,
    transcribed   INT NOT NULL DEFAULT 0,
    mentions      INT NOT NULL DEFAULT 0,
    error         TEXT
);

CREATE INDEX IF NOT EXISTS idx_videos_published    ON videos(published_at);
CREATE INDEX IF NOT EXISTS idx_videos_stream_published ON videos(channel_id, is_short, published_at DESC);
CREATE INDEX IF NOT EXISTS idx_videos_transcript   ON videos(transcript_status);
CREATE INDEX IF NOT EXISTS idx_videos_extract      ON videos(extract_status);
CREATE INDEX IF NOT EXISTS idx_mentions_symbol     ON mentions(resolved_symbol);
CREATE INDEX IF NOT EXISTS idx_mentions_video      ON mentions(video_id);
CREATE INDEX IF NOT EXISTS idx_runs_started         ON runs(started_at DESC);

-- Extraction slice: flag whether a mention came from the transcript or the
-- (lower-trust) description. Idempotent so re-running schema.sql is safe.
ALTER TABLE mentions ADD COLUMN IF NOT EXISTS source TEXT;  -- transcript | description

-- Per-mention note + conviction (idempotent)
ALTER TABLE mentions ADD COLUMN IF NOT EXISTS note TEXT;
ALTER TABLE mentions ADD COLUMN IF NOT EXISTS conviction INT;
ALTER TABLE mentions ADD COLUMN IF NOT EXISTS long_note TEXT;

-- Channel enable/disable flag (source of truth is this table)
ALTER TABLE channels ADD COLUMN IF NOT EXISTS active BOOLEAN DEFAULT true;
ALTER TABLE channels ADD COLUMN IF NOT EXISTS platform TEXT DEFAULT 'youtube';
UPDATE channels SET platform = 'youtube' WHERE platform IS NULL;
ALTER TABLE channels ALTER COLUMN platform SET NOT NULL;

-- Retry metadata. These ALTERs upgrade databases created by earlier versions.
ALTER TABLE videos ADD COLUMN IF NOT EXISTS transcript_attempts INT DEFAULT 0;
ALTER TABLE videos ADD COLUMN IF NOT EXISTS transcript_last_error TEXT;
ALTER TABLE videos ADD COLUMN IF NOT EXISTS transcript_next_retry_at TIMESTAMPTZ;
ALTER TABLE videos ADD COLUMN IF NOT EXISTS extract_attempts INT DEFAULT 0;
ALTER TABLE videos ADD COLUMN IF NOT EXISTS extract_last_error TEXT;
ALTER TABLE videos ADD COLUMN IF NOT EXISTS extract_next_retry_at TIMESTAMPTZ;
UPDATE videos SET transcript_attempts = 0 WHERE transcript_attempts IS NULL;
UPDATE videos SET extract_attempts = 0 WHERE extract_attempts IS NULL;
ALTER TABLE videos ALTER COLUMN transcript_attempts SET NOT NULL;
ALTER TABLE videos ALTER COLUMN extract_attempts SET NOT NULL;
CREATE INDEX IF NOT EXISTS idx_videos_transcript_retry ON videos(transcript_next_retry_at);
CREATE INDEX IF NOT EXISTS idx_videos_extract_retry ON videos(extract_next_retry_at);

-- Client-generated idempotency key prevents duplicate run rows after an ambiguous retry.
ALTER TABLE runs ADD COLUMN IF NOT EXISTS run_key TEXT
    DEFAULT md5(random()::text || clock_timestamp()::text);
UPDATE runs SET run_key = md5(random()::text || clock_timestamp()::text) WHERE run_key IS NULL;
ALTER TABLE runs ALTER COLUMN run_key SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_runs_run_key ON runs(run_key);

-- Older deployments allowed null start times and did not preserve the default.
-- Backfill with the best timestamp still available and repair the contract.
ALTER TABLE runs ALTER COLUMN started_at SET DEFAULT now();
UPDATE runs SET started_at = COALESCE(finished_at, now()) WHERE started_at IS NULL;
ALTER TABLE runs ALTER COLUMN started_at SET NOT NULL;

-- One transaction replaces an extraction, so a failed insert cannot erase good mentions.
CREATE OR REPLACE FUNCTION public.replace_video_extraction(
    p_video_id TEXT,
    p_summary TEXT,
    p_source TEXT,
    p_mentions JSONB,
    p_attempts INT
) RETURNS VOID
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
    DELETE FROM public.mentions WHERE video_id = p_video_id;

    INSERT INTO public.mentions (
        video_id, raw_mention, resolved_symbol, instrument_type, action,
        conviction, note, long_note, confidence, evidence, source
    )
    SELECT
        p_video_id, x.raw_mention, x.resolved_symbol, x.instrument_type, x.action,
        x.conviction, x.note, x.long_note, x.confidence, x.evidence, p_source
    FROM jsonb_to_recordset(COALESCE(p_mentions, '[]'::jsonb)) AS x(
        raw_mention TEXT,
        resolved_symbol TEXT,
        instrument_type TEXT,
        action TEXT,
        conviction INT,
        note TEXT,
        long_note TEXT,
        confidence REAL,
        evidence TEXT
    );

    UPDATE public.videos
    SET summary = p_summary,
        extract_status = 'done',
        extract_attempts = p_attempts,
        extract_last_error = NULL,
        extract_next_retry_at = NULL
    WHERE video_id = p_video_id;
END;
$$;

REVOKE ALL ON FUNCTION public.replace_video_extraction(TEXT, TEXT, TEXT, JSONB, INT)
    FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.replace_video_extraction(TEXT, TEXT, TEXT, JSONB, INT)
    TO service_role;

-- Exact per-feed cursors prevent one healthy feed from hiding gaps in another feed.
CREATE OR REPLACE FUNCTION public.latest_stream_watermarks()
RETURNS TABLE (channel_id TEXT, is_short BOOLEAN, published_at TIMESTAMPTZ)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
    SELECT v.channel_id, COALESCE(v.is_short, false), max(v.published_at)
    FROM public.videos AS v
    WHERE v.published_at IS NOT NULL
    GROUP BY v.channel_id, COALESCE(v.is_short, false);
$$;

REVOKE ALL ON FUNCTION public.latest_stream_watermarks() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.latest_stream_watermarks() TO service_role;

-- The app embeds a publishable anon key and is read-only. Keep all writes server-side.
ALTER TABLE public.channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.videos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.mentions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.runs ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON TABLE public.channels, public.videos, public.mentions, public.runs
    FROM anon, authenticated;
GRANT SELECT ON TABLE public.channels, public.videos, public.mentions, public.runs
    TO anon, authenticated;

DROP POLICY IF EXISTS "public read channels" ON public.channels;
DROP POLICY IF EXISTS "public read videos" ON public.videos;
DROP POLICY IF EXISTS "public read mentions" ON public.mentions;
DROP POLICY IF EXISTS "public read runs" ON public.runs;
CREATE POLICY "public read channels" ON public.channels FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public read videos" ON public.videos FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public read mentions" ON public.mentions FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public read runs" ON public.runs FOR SELECT TO anon, authenticated USING (true);

-- EOD close cache for price-tracking features (radar, creator scorecards).
-- Populated from Yahoo Finance's free chart API since NSE/BSE has no official
-- free EOD feed; symbol matches mentions.resolved_symbol.
CREATE TABLE IF NOT EXISTS price_points (
    symbol      TEXT NOT NULL,
    price_date  DATE NOT NULL,
    close       NUMERIC NOT NULL,
    fetched_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (symbol, price_date)
);
CREATE INDEX IF NOT EXISTS idx_price_points_symbol ON price_points(symbol, price_date DESC);

ALTER TABLE public.price_points ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.price_points FROM anon, authenticated;
GRANT SELECT ON TABLE public.price_points TO anon, authenticated;
DROP POLICY IF EXISTS "public read price_points" ON public.price_points;
CREATE POLICY "public read price_points" ON public.price_points FOR SELECT TO anon, authenticated USING (true);

-- One row per symbol's most recent close, so the app can fetch "current price"
-- for a set of symbols without pulling each symbol's full 2-year history.
CREATE OR REPLACE VIEW public.latest_prices AS
SELECT DISTINCT ON (symbol) symbol, price_date, close
FROM public.price_points
ORDER BY symbol, price_date DESC;

ALTER VIEW public.latest_prices SET (security_invoker = true);
GRANT SELECT ON public.latest_prices TO anon, authenticated;

-- Personal watchlist ("radar"): the app captures entry_price itself at the
-- moment a pick is added, so it's a plain snapshot rather than a foreign key
-- into price_points. This is the one table the (single-user, no-login) app
-- writes directly: the anon key may INSERT a pick and DELETE it later, but
-- every other table — and every other operation here — stays read-only.
CREATE TABLE IF NOT EXISTS watchlist (
    id           BIGSERIAL PRIMARY KEY,
    symbol       TEXT NOT NULL,
    added_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    entry_price  NUMERIC,
    note         TEXT
);
CREATE INDEX IF NOT EXISTS idx_watchlist_symbol ON watchlist(symbol);

ALTER TABLE public.watchlist ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.watchlist FROM anon, authenticated;
GRANT SELECT, INSERT, DELETE ON TABLE public.watchlist TO anon, authenticated;
DROP POLICY IF EXISTS "public read watchlist" ON public.watchlist;
DROP POLICY IF EXISTS "public add to watchlist" ON public.watchlist;
DROP POLICY IF EXISTS "public remove from watchlist" ON public.watchlist;
CREATE POLICY "public read watchlist" ON public.watchlist FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public add to watchlist" ON public.watchlist FOR INSERT TO anon, authenticated WITH CHECK (true);
CREATE POLICY "public remove from watchlist" ON public.watchlist FOR DELETE TO anon, authenticated USING (true);

-- Symbol -> registered company name, so the app can show "RELIANCE — Reliance
-- Industries Limited" instead of a bare ticker. Sourced from NSE's public
-- equity list (see normalize.sync_instrument_names) — the broker instrument
-- master's own `name` field turned out to just repeat the ticker, so it's
-- not useful for this. Covers NSE-listed symbols only.
CREATE TABLE IF NOT EXISTS instrument_names (
    symbol      TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.instrument_names ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.instrument_names FROM anon, authenticated;
GRANT SELECT ON TABLE public.instrument_names TO anon, authenticated;
DROP POLICY IF EXISTS "public read instrument_names" ON public.instrument_names;
CREATE POLICY "public read instrument_names" ON public.instrument_names FOR SELECT TO anon, authenticated USING (true);

-- Per-creator forward-return performance: for every bullish, resolved stock
-- call (buy / future_opportunity / wait_for_dip), the entry price is the
-- first cached close on or after the mention's publish date, and the
-- current price is the latest cached close. Aggregated per creator into a
-- sample size, average return, hit rate, and the Nifty 50's return over the
-- same days. This is deliberately a view (computed in Postgres, not fetched
-- raw and crunched on the phone) since it joins mentions against the full
-- price_points history — pushing that join to the database keeps the app's
-- payload to one small row per creator instead of pulling years of daily
-- closes down to compute client-side.
-- security_invoker means the querying role's own grants/RLS apply — already
-- fine here since every underlying table already grants anon/authenticated
-- read access.
CREATE OR REPLACE VIEW public.creator_scorecard AS
WITH bullish_calls AS (
    SELECT
        m.id,
        v.channel_id,
        m.resolved_symbol AS symbol,
        v.published_at::date AS call_date
    FROM public.mentions m
    JOIN public.videos v ON v.video_id = m.video_id
    WHERE m.instrument_type = 'stock'
      AND m.resolved_symbol IS NOT NULL
      AND m.action IN ('buy', 'future_opportunity', 'wait_for_dip')
      AND m.source IS DISTINCT FROM 'description'
      AND (m.confidence IS NULL OR m.confidence >= 0.55)
),
scored_calls AS (
    -- LATERAL + LIMIT 1 reads one row per call from the (symbol, price_date) key
    -- instead of sorting the whole price history.
    SELECT
        bc.channel_id,
        (latest.close - entry.close) / NULLIF(entry.close, 0) * 100 AS return_pct,
        (nifty_latest.close - nifty_entry.close) / NULLIF(nifty_entry.close, 0) * 100 AS nifty_pct
    FROM bullish_calls bc
    CROSS JOIN LATERAL (
        SELECT close, price_date FROM public.price_points
        WHERE symbol = bc.symbol AND price_date >= bc.call_date
        ORDER BY price_date LIMIT 1
    ) entry
    CROSS JOIN LATERAL (
        SELECT close, price_date FROM public.price_points
        WHERE symbol = bc.symbol
        ORDER BY price_date DESC LIMIT 1
    ) latest
    -- The Nifty 50 over the same days as the call.
    LEFT JOIN LATERAL (
        SELECT close FROM public.price_points
        WHERE symbol = 'INDEX:NIFTY_50' AND price_date <= entry.price_date
        ORDER BY price_date DESC LIMIT 1
    ) nifty_entry ON true
    LEFT JOIN LATERAL (
        SELECT close FROM public.price_points
        WHERE symbol = 'INDEX:NIFTY_50' AND price_date <= latest.price_date
        ORDER BY price_date DESC LIMIT 1
    ) nifty_latest ON true
)
SELECT
    c.channel_id,
    c.name AS creator_name,
    c.source_type,
    c.is_sebi_registered,
    COUNT(*) AS sample_size,
    ROUND(AVG(sc.return_pct)::numeric, 2) AS avg_return_pct,
    ROUND(
        (COUNT(*) FILTER (WHERE sc.return_pct > 0))::numeric / NULLIF(COUNT(*), 0) * 100, 1
    ) AS hit_rate_pct,
    ROUND(AVG(sc.nifty_pct)::numeric, 2) AS avg_nifty_pct,
    ROUND(
        (COUNT(*) FILTER (WHERE sc.return_pct > sc.nifty_pct))::numeric
            / NULLIF(COUNT(sc.nifty_pct), 0) * 100, 1
    ) AS beat_nifty_pct
FROM scored_calls sc
JOIN public.channels c ON c.channel_id = sc.channel_id
GROUP BY c.channel_id, c.name, c.source_type, c.is_sebi_registered;

ALTER VIEW public.creator_scorecard SET (security_invoker = true);
GRANT SELECT ON public.creator_scorecard TO anon, authenticated;

-- IPOs: details, unofficial grey-market premium (GMP) per source per day, and the
-- creator mentions that are about each IPO (see sangam/ipo.py). An IPO has no
-- exchange symbol while creators discuss it, hence the separate link table.
CREATE TABLE IF NOT EXISTS ipos (
    ipo_id            TEXT PRIMARY KEY,
    name              TEXT NOT NULL,
    symbol            TEXT,
    segment           TEXT,             -- mainboard | sme
    price_low         NUMERIC,
    price_high        NUMERIC,
    min_shares        INT,              -- smallest application, already 2 lots for SME
    issue_size_cr     NUMERIC,
    open_date         DATE,
    close_date        DATE,
    listing_date      DATE,             -- expected until listing_price is set
    listing_price     NUMERIC,
    subscribed_times  NUMERIC,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS ipo_gmp (
    ipo_id      TEXT NOT NULL REFERENCES ipos(ipo_id) ON DELETE CASCADE,
    source      TEXT NOT NULL,
    quote_date  DATE NOT NULL,
    gmp         NUMERIC NOT NULL,
    as_of       TIMESTAMPTZ NOT NULL,   -- when the source says it was updated
    PRIMARY KEY (ipo_id, source, quote_date)
);

CREATE TABLE IF NOT EXISTS ipo_mentions (
    mention_id  BIGINT PRIMARY KEY REFERENCES mentions(id) ON DELETE CASCADE,
    ipo_id      TEXT NOT NULL REFERENCES ipos(ipo_id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_ipo_mentions_ipo ON ipo_mentions(ipo_id);

ALTER TABLE public.ipos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ipo_gmp ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ipo_mentions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.ipos, public.ipo_gmp, public.ipo_mentions FROM anon, authenticated;
GRANT SELECT ON TABLE public.ipos, public.ipo_gmp, public.ipo_mentions TO anon, authenticated;
DROP POLICY IF EXISTS "public read ipos" ON public.ipos;
DROP POLICY IF EXISTS "public read ipo_gmp" ON public.ipo_gmp;
DROP POLICY IF EXISTS "public read ipo_mentions" ON public.ipo_mentions;
CREATE POLICY "public read ipos" ON public.ipos FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public read ipo_gmp" ON public.ipo_gmp FOR SELECT TO anon, authenticated USING (true);
CREATE POLICY "public read ipo_mentions" ON public.ipo_mentions FOR SELECT TO anon, authenticated USING (true);

-- One row per IPO with its latest quote from each source. Sources that stopped
-- updating are left out of the average: only quotes within 36 hours of that IPO's
-- newest one count.
CREATE OR REPLACE VIEW public.ipo_board AS
WITH latest AS (
    SELECT DISTINCT ON (ipo_id, source) ipo_id, source, gmp, as_of
    FROM public.ipo_gmp
    ORDER BY ipo_id, source, as_of DESC
),
fresh AS (
    SELECT l.*
    FROM latest l
    JOIN (SELECT ipo_id, MAX(as_of) AS newest FROM latest GROUP BY ipo_id) n USING (ipo_id)
    WHERE l.as_of >= n.newest - INTERVAL '36 hours'
)
SELECT
    i.*,
    g.gmp_avg, g.gmp_low, g.gmp_high,
    COALESCE(g.quotes, '[]'::json) AS quotes
FROM public.ipos i
LEFT JOIN (
    SELECT
        ipo_id,
        ROUND(AVG(gmp), 2) AS gmp_avg, MIN(gmp) AS gmp_low, MAX(gmp) AS gmp_high,
        json_agg(json_build_object('source', source, 'gmp', gmp, 'as_of', as_of) ORDER BY source) AS quotes
    FROM fresh
    GROUP BY ipo_id
) g USING (ipo_id);

ALTER VIEW public.ipo_board SET (security_invoker = true);
GRANT SELECT ON public.ipo_board TO anon, authenticated;
