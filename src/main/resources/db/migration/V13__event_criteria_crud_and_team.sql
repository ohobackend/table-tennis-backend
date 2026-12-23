-- V13: Support TEAM category and EventCriteria CRUD (wider division_range/description, optional description, team entry order)

ALTER TABLE event_criteria
    DROP CONSTRAINT IF EXISTS event_criteria_category_check,
    ADD CONSTRAINT event_criteria_category_check CHECK (category IN ('SINGLES', 'DOUBLES', 'MIXED_DOUBLES', 'TEAM')),
    ALTER COLUMN division_range TYPE VARCHAR(100),
    ALTER COLUMN description TYPE VARCHAR(500),
    ALTER COLUMN description DROP NOT NULL;

ALTER TABLE competition
    ALTER COLUMN description TYPE VARCHAR(500);

ALTER TABLE competition_entry_member
    DROP CONSTRAINT IF EXISTS competition_entry_member_member_order_check,
    ADD CONSTRAINT competition_entry_member_member_order_check CHECK (member_order >= 1);
