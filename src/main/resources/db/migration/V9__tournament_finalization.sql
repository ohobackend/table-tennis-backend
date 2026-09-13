ALTER TABLE tournament
    ADD COLUMN is_finalized CHAR(1) NOT NULL DEFAULT 'N' CHECK (is_finalized IN ('Y','N')),
    ADD COLUMN finalized_at TIMESTAMPTZ;