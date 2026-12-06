-- The half length a game was set up with, in minutes (the starting team screen can change it before
-- kickoff). Null for games created before this: their kickoff keeps the length it started with.

ALTER TABLE public.matches
    ADD COLUMN planned_half_length_minutes integer;
