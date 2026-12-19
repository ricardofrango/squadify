-- The scout's rating of an opponent player: 0 to 10, one decimal place. Optional, like every field.
ALTER TABLE public.opponent_players ADD COLUMN IF NOT EXISTS rating numeric(3,1) NULL;
ALTER TABLE public.opponent_players DROP CONSTRAINT IF EXISTS opponent_players_rating_range;
ALTER TABLE public.opponent_players ADD CONSTRAINT opponent_players_rating_range CHECK (rating BETWEEN 0 AND 10);
