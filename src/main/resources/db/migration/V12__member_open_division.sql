-- V12: Add optional open_division column to member table
ALTER TABLE member
    ADD COLUMN open_division VARCHAR(20);
