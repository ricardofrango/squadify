-- Indexes for the lookups every request makes (TECHNICAL_DECISIONS §94). Before this only primary keys and
-- unique constraints were indexed, so a game's score, a team's games, a club's age groups or a coach's
-- staff roles were read by scanning the whole table. Plain CREATE INDEX: the tables are small, so the short
-- lock while each is built is harmless.
CREATE INDEX IF NOT EXISTS idx_match_events_match ON public.match_events (match_id);
CREATE INDEX IF NOT EXISTS idx_matches_team ON public.matches (team_id);
CREATE INDEX IF NOT EXISTS idx_matches_club_date ON public.matches (club_id, date_time);
CREATE INDEX IF NOT EXISTS idx_age_groups_club ON public.age_groups (club_id);
CREATE INDEX IF NOT EXISTS idx_teams_club ON public.teams (club_id);
CREATE INDEX IF NOT EXISTS idx_teams_age_group ON public.teams (age_group_id);
CREATE INDEX IF NOT EXISTS idx_opponents_club ON public.opponents (club_id);
CREATE INDEX IF NOT EXISTS idx_players_club ON public.players (club_id);
CREATE INDEX IF NOT EXISTS idx_age_group_staff_user_age_group ON public.age_group_staff (user_id, age_group_id);
CREATE INDEX IF NOT EXISTS idx_age_group_staff_age_group ON public.age_group_staff (age_group_id);
CREATE INDEX IF NOT EXISTS idx_club_members_user ON public.club_members (user_id);
CREATE INDEX IF NOT EXISTS idx_fcm_tokens_user ON public.fcm_tokens (user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON public.refresh_tokens (user_id);
CREATE INDEX IF NOT EXISTS idx_match_call_ups_player ON public.match_call_ups (player_id);
CREATE INDEX IF NOT EXISTS idx_match_player_stats_player ON public.match_player_stats (player_id);
CREATE INDEX IF NOT EXISTS idx_staff_invites_age_group ON staff_invites (age_group_id);
