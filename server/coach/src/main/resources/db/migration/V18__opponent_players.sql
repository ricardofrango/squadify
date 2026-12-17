-- Opponent players: the scouting list (docs/superpowers/specs/2026-12-17-opponent-players-design.md).
-- A player belongs to one opponent; a game links to the players seen in it. Every field is optional
-- (the app refuses an all-empty row). created_by is set null if that user is deleted.
CREATE TABLE IF NOT EXISTS public.opponent_players (
    id uuid PRIMARY KEY,
    opponent_id uuid NOT NULL,
    shirt_number integer NULL,
    name varchar(255) NULL,
    birth_year integer NULL,
    position varchar(20) NULL,
    notes text NULL,
    created_by uuid NULL,
    created_at timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_opponent_players_opponent_id__id FOREIGN KEY (opponent_id) REFERENCES public.opponents (id) ON UPDATE RESTRICT ON DELETE CASCADE,
    CONSTRAINT fk_opponent_players_created_by__id FOREIGN KEY (created_by) REFERENCES public.users (id) ON UPDATE RESTRICT ON DELETE SET NULL,
    CONSTRAINT opponent_players_shirt_number_range CHECK (shirt_number BETWEEN 1 AND 99),
    CONSTRAINT opponent_players_birth_year_range CHECK (birth_year BETWEEN 1900 AND 2100)
);
CREATE INDEX IF NOT EXISTS idx_opponent_players_opponent ON public.opponent_players (opponent_id);

CREATE TABLE IF NOT EXISTS public.match_opponent_players (
    match_id uuid NOT NULL,
    opponent_player_id uuid NOT NULL,
    PRIMARY KEY (match_id, opponent_player_id),
    CONSTRAINT fk_match_opponent_players_match_id__id FOREIGN KEY (match_id) REFERENCES public.matches (id) ON UPDATE RESTRICT ON DELETE CASCADE,
    CONSTRAINT fk_match_opponent_players_opponent_player_id__id FOREIGN KEY (opponent_player_id) REFERENCES public.opponent_players (id) ON UPDATE RESTRICT ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_match_opponent_players_player ON public.match_opponent_players (opponent_player_id);

-- Replaced by the scouting list above; alpha, so the old free text is not migrated.
ALTER TABLE public.match_reports DROP COLUMN IF EXISTS opponent_best_players;
