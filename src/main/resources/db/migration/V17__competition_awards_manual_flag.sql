-- V17: Track whether competition awards have been manually saved/managed (including explicit empty unconfirmed state)
ALTER TABLE competition
    ADD COLUMN IF NOT EXISTS awards_manually_managed BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE competition c
SET awards_manually_managed = TRUE
WHERE c.awards_confirmed = TRUE
   OR EXISTS (SELECT 1 FROM competition_award ca WHERE ca.competition_id = c.competition_id);
