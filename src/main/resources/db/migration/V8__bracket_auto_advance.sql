ALTER TABLE "match"
    ADD COLUMN next_match_slot VARCHAR(10) CHECK (next_match_slot IN ('SIDE_A','SIDE_B')),
    ADD COLUMN is_bye CHAR(1) NOT NULL DEFAULT 'N' CHECK (is_bye IN ('Y','N')),
    ADD COLUMN walkover_reason VARCHAR(3) CHECK (walkover_reason IN ('WO','RET','DSQ'));
ALTER TABLE "match" DROP CONSTRAINT match_status_check;
ALTER TABLE "match" ADD CONSTRAINT match_status_check CHECK (status IN ('SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED','WALKOVER'));
CREATE UNIQUE INDEX uq_match_next_slot ON "match"(next_match_id,next_match_slot) WHERE next_match_id IS NOT NULL AND next_match_slot IS NOT NULL;