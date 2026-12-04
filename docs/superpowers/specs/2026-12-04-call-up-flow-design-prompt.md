Design the screens a game goes through before kickoff in Squadcall (both the clubs app and the coach
app, which share these screens): the game screen, a new call-up screen, and the starting team screen.
Use Squadcall's existing look from the earlier canvases (Full stats, Match details, the live pitch,
Home v2): light grey screens with content in white sections outlined in grey, the pitch green as the
action colour, the app's player rows (photo with the shirt number under it, or a head-and-shoulders
placeholder), filter chips that open bottom sheets, and the dark live console for the pitch. The app
is in Portuguese (Portugal); write all copy in PT.

Never write "onze" or "XI": games are 5, 7, 9 or 11-a-side. The starting team is the "equipa inicial".

The flow is: Convocar → Fechar convocatória → Definir equipa inicial → Iniciar jogo. Each step has
one clear button, and what someone sees depends on what they may do.

## 1. The game screen, before kickoff (Match details)

Keep today's header (the two teams' crests and names, date and kickoff time) and the Detalhes card
(Adversário, Tipo, Formato e.g. 7x7, Data, Hora, Local with a directions link, Notas). Below it a
"Convocatória" section, and one full-width button at the bottom. Draw these states, phone portrait:

a. **Someone who can call up, no call-up yet:** the section says "Ainda não há convocatória"; button
   CONVOCAR.
b. **Call-up closed, the person can call up and start the game:** section title "Convocatória · 9"
   with an "Editar" link on the right, then the called-up players only, sorted goalkeeper to striker
   (photo badge, name, position), read-only. Button DEFINIR EQUIPA INICIAL.
c. **Same, after the starting team is saved:** button VER EQUIPA INICIAL.
d. **View only (e.g. a parent), call-up not closed:** only the header and Detalhes. No message, no
   button.
e. **View only, call-up closed:** Detalhes and the called-up players, read-only. No "Editar", no
   button, no rankings.
f. **Can start the game but not call up, call-up not closed:** "A convocatória ainda não foi feita"
   in the section, no button. Once closed it looks like (b) without "Editar".

## 2. The call-up screen (new)

Opened by CONVOCAR or "Editar". Top bar: back arrow, title "Convocatória", subtitle "Sáb 14 nov · vs
Benfica".

- **Filter chips**, in one row that scrolls sideways, each opening a bottom sheet (as in Full stats):
  - "Últimos 7 dias" (the period; the default). Its sheet: Últimos 7 dias, Último mês, Esta época,
    Personalizado (from / to dates).
  - "Todas as posições". Its sheet: Todas as posições, Guarda-redes, Defesa, Médio, Extremo, Avançado.
- **A table** like Full stats, with columns: a tick · Jogador · Posição · Ranking.
  - Ranking is the player's final ranking for the period, two decimals (8.40), as a badge in the
    ranking colour bands (0–4 red, 5–6 amber, 7–8 green, 9–10 deep green); "—" outlined when unrated.
  - Tapping the Jogador, Posição or Ranking header sorts by it; tapping again reverses it; an arrow by
    the sorted header. It opens sorted by Ranking, highest first.
  - Tapping a row ticks or unticks the player; ticked rows are clearly marked, and rows don't move.
  - A player who is in the saved starting team has a small "Equipa inicial" tag.
  - Show about 14 players, 9 ticked, one tagged "Equipa inicial", two unrated.
- **Footer**, fixed: "9 convocados · mínimo 7" and the button FECHAR CONVOCATÓRIA (disabled below the
  minimum).
- Also draw: the period sheet open; the position filter set to "Defesa" (only defenders shown, the
  count still 9); the button disabled at 5 ticked; and the confirmation when closing would take a
  starter out: "Rui Costa está na equipa inicial. Ao sair da convocatória, a posição fica vazia."
  with "Fechar convocatória" and "Voltar".
- A variant for someone who can't see ratings: no Ranking column and no period chip, sorted by
  position.

## 3. The starting team screen

Today's dark pre-kickoff pitch, which already exists: tap an empty position to pick a player, hold a
player to drag, a formation chip (e.g. 2-3-1) at the top, the bench under the pitch. Give it two
modes:

a. **Editing:** the pitch with some positions filled and some empty ("+"), the bench ("Suplentes"),
   "Faltam 2 posições", and one button GUARDAR EQUIPA INICIAL (disabled until every position is
   filled). Also draw it with every position filled and the button enabled.
b. **Saved:** the same pitch, read-only, every position filled with the player's badge and name; the
   bench under it; a "Duração da parte: 30 min" picker; two buttons side by side, EDITAR (secondary,
   outlined) and INICIAR JOGO (primary, green).

Draw both modes in phone portrait, and the saved mode lying down (landscape), where the pitch sits on
the left and the matchup, bench and buttons on the right, as the live screen does today.

## Also

- The game screen (b) and the call-up table on an unfolded foldable / tablet (about 840 dp wide),
  where the table can show its columns with more room.
- Keep every control from the existing component set (primary button, outlined secondary button,
  chips, bottom sheets, dialogs); destructive or "ends something" actions in red only where they are
  today.
