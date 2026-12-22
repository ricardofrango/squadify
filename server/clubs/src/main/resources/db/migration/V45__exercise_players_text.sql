-- The players needed is free text now ("1x1 + GK"), up to 30 characters. Replaces the number from V44.
ALTER TABLE public.training_exercises DROP CONSTRAINT training_exercises_players_check;
ALTER TABLE public.training_exercises ALTER COLUMN players_needed TYPE character varying(30) USING players_needed::text;
ALTER TABLE public.training_exercises ADD CONSTRAINT training_exercises_players_check CHECK (
    players_needed IS NULL OR char_length(players_needed) BETWEEN 1 AND 30);
