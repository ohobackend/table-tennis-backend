ALTER TABLE "group"
    ADD COLUMN is_finalized CHAR(1) NOT NULL DEFAULT 'N' CHECK (is_finalized IN ('Y','N')),
    ADD COLUMN finalized_at TIMESTAMPTZ,
    ADD COLUMN tie_break_note VARCHAR(500);
