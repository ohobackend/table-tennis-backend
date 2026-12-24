-- V14: Support individual pre-registration and auto/manual team formation in competition_entry

ALTER TABLE competition_entry
    ADD COLUMN entry_kind VARCHAR(20) NOT NULL DEFAULT 'INDIVIDUAL',
    ADD COLUMN team_generation_type VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN auto_batch_id VARCHAR(36),
    ADD COLUMN team_no INTEGER;

ALTER TABLE competition_entry
    ADD CONSTRAINT competition_entry_kind_check
        CHECK (entry_kind IN ('INDIVIDUAL', 'PAIR', 'TEAM')),
    ADD CONSTRAINT competition_entry_team_generation_type_check
        CHECK (team_generation_type IN ('MANUAL', 'AUTO')),
    ADD CONSTRAINT competition_entry_team_no_check
        CHECK (team_no IS NULL OR team_no >= 1);

-- Backfill existing entries based on member count (and TEAM event format for 2-member manual teams)
UPDATE competition_entry ce
SET entry_kind = sub.resolved_kind,
    team_generation_type = 'MANUAL'
FROM (
    SELECT ce2.entry_id,
           CASE
               WHEN COALESCE(m.cnt, 0) <= 1 THEN 'INDIVIDUAL'
               WHEN m.cnt >= 3 THEN 'TEAM'
               WHEN m.cnt = 2 AND (c.event_type = 'TEAM' OR c.match_format = 'TEAM') THEN 'TEAM'
               ELSE 'PAIR'
           END AS resolved_kind
    FROM competition_entry ce2
    JOIN competition c ON c.competition_id = ce2.competition_id
    LEFT JOIN (
        SELECT entry_id, COUNT(*) AS cnt
        FROM competition_entry_member
        GROUP BY entry_id
    ) m ON m.entry_id = ce2.entry_id
) sub
WHERE ce.entry_id = sub.entry_id;

CREATE INDEX idx_comp_entry_comp_kind_gen
    ON competition_entry(competition_id, entry_kind, team_generation_type);

CREATE INDEX idx_comp_entry_auto_batch
    ON competition_entry(auto_batch_id)
    WHERE auto_batch_id IS NOT NULL;
