-- V16: Support 7/8/9-set team matches (bestOf 3,5,7,8,9 and set_number 1..9) and optional draw_play_all_sets

ALTER TABLE tournament_rule
    DROP CONSTRAINT IF EXISTS tournament_rule_best_of_check,
    ADD CONSTRAINT tournament_rule_best_of_check CHECK (best_of IN (3, 5, 7, 8, 9));

ALTER TABLE set_score
    DROP CONSTRAINT IF EXISTS set_score_set_number_check,
    ADD CONSTRAINT set_score_set_number_check CHECK (set_number BETWEEN 1 AND 9);

ALTER TABLE competition
    ADD COLUMN IF NOT EXISTS draw_play_all_sets BOOLEAN NOT NULL DEFAULT FALSE;
