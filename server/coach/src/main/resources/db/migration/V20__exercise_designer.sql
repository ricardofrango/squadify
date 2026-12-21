-- The exercise designer: how many players and how much space an exercise needs, its drawing (the JSON of
-- ExerciseDiagram), its tags (a JSON list of codes), its format and the recommended ages. All optional.
ALTER TABLE public.training_exercises
    ADD COLUMN players_needed integer,
    ADD COLUMN area_length_m integer,
    ADD COLUMN area_width_m integer,
    ADD COLUMN diagram text,
    ADD COLUMN tags text DEFAULT '[]' NOT NULL,
    ADD COLUMN format character varying(20),
    ADD COLUMN age_from integer,
    ADD COLUMN age_to integer,
    ADD CONSTRAINT training_exercises_players_check CHECK (players_needed IS NULL OR players_needed BETWEEN 1 AND 99),
    ADD CONSTRAINT training_exercises_area_check CHECK (
        (area_length_m IS NULL) = (area_width_m IS NULL)
        AND (area_length_m IS NULL OR area_length_m BETWEEN 1 AND 200)
        AND (area_width_m IS NULL OR area_width_m BETWEEN 1 AND 200)),
    ADD CONSTRAINT training_exercises_ages_check CHECK (
        (age_from IS NULL OR age_from BETWEEN 3 AND 99)
        AND (age_to IS NULL OR age_to BETWEEN 3 AND 99)
        AND (age_from IS NULL OR age_to IS NULL OR age_from <= age_to));
