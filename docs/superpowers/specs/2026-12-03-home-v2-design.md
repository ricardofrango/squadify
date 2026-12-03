# Coach app Home v2: age groups, not spaces

Approved in conversation, 2026-12-03. Design: Claude Design artifact "Squadcall Coach — Escalões, espaço e
assistente", pages "4 · Início — escalões", "5 · Menu +", "6 · Menu lateral", "7 · O meu espaço" (the
component boards `CoachHome.dc.html` and `MySpaceScreen.dc.html` hold every state; the canvas notes say
what each tap does).

## Why

Today Home lists **spaces**: the coach's own space card (with a "create age groups" button) and the spaces
they're staff in. A coach who only joined someone's age group sees a "create your space" card above it,
which reads as if they had to create one. The developer wants Home to be about the **age groups** they
coach; the space becomes a background thing the owner reaches from the side menu.

**Staff join age groups, not spaces** (the developer, 2026-12-03). A staff member never sees another
coach's space or its opponents list; they meet opponents only when creating a game (pick one or create
one, as today).

## Goals

1. **Home lists age groups only** — option A: two sections, "Criados por ti" (the age groups of the space
   they own) then "Partilhados contigo" (the ones they're staff on in other spaces). Section titles (with a
   count) only when both sections have age groups. Each section sorted by **age group name**
   (case-insensitive; there's no club entity, the user types the club into the name); **locked last** in
   its section. Each card: crest (`AgeGroupCrest`), name, "Teu" badge (own) or "de {owner}" (shared),
   "Novo" badge, "Bloqueado" badge, "Nascidos em {years}", teams ("3 equipas · A, B, C"), and a "Próximo
   jogo · {date} · vs {opponent}" strip (not on locked cards). A locked card is dimmed with an amber strip
   ("Bloqueado no plano … · Ver planos").
   - Tap a card → the age group's screen (the shared `AgeGroupDetails`). Tap a locked card → Plans.
   - Pull down → refresh (content stays). First load → skeleton cards in the list's layout. Failure with
     nothing loaded → the error state with "Tentar outra vez".
   - Lying down and on wide screens (foldable unfolded, tablet): two columns, content width capped
     (792dp / 1040dp as in the design), centred.
2. **Joined-only** (no space of their own): just their age groups, no section titles, no create card.
3. **Empty** (no space, no age groups): a welcome ("Bem-vindo ao Squadcall, {first name}") with two big
   choices — "Criar os meus escalões" (→ the wizard; it creates the space when they tap Criar, as today)
   and "Entrar com um código". No FAB on this state. Side by side lying down / wide.
4. **"+" FAB** (not on loading, error or empty) → a modal bottom sheet "Adicionar": "Criar escalões"
   (subtitle "No teu espaço", or "Cria também o teu espaço" without one), "Entrar com um código",
   "Importar um escalão da app de clubes" (owners only: hidden without a space). Scrim, swipe down or back
   closes it. Max 560dp wide, centred, on wide screens. The FAB sits 16dp above the ad banner.
5. **☰ side menu**: a header with the user's initials, name and email; "Os meus escalões" (current);
   "O meu espaço" with "{space name} · {plan}" under it (plan only while plans are on), or without a
   space an "Ainda sem espaço" info line above "Criar o meu espaço" (→ wizard); then Planos (same rule as
   today: an owner, plans on), Conta, the privacy options (as today, where required), and Terminar sessão,
   which now asks to confirm. "Criar escalões" and "Entrar com um código" leave the menu (they're in +).
6. **"O meu espaço"** (owner only) — the space, not its age groups. Tabs **Adversários | Definições**:
   - Adversários: today's opponents list (search as you type, "+ Novo adversário", empty state; no result →
     offer to create one with the typed name).
   - Definições: the space's name and sport, **read-only** (the developer, 2026-12-03: renaming the space
     and giving it an image come in a later PR; no edit exists today), the Plan card (usage this season,
     "Ver planos"), "Escalões deste espaço" (each row → the age group's screen; ⋮ → edit / delete with
     confirmation), "Importar da app de clubes", and delete space (as today).
   - Wide screens: both side by side, no tabs.
7. **Leave one age group** (staff): "Sair deste escalão" on the age group's screen, coach app only, shown
   only to a staff member who isn't the space's owner. Password to confirm, as "leave space" today. Back to
   Home, which no longer lists it.
8. After the wizard creates age groups, the app returns to **Home** (not space details) with the new ones
   marked "Novo" (green border, as the design) and the existing "created" message.

### Calls made after the builder check (mine, for the developer to check)

- **A locked card shared with you** (another coach's plan locks it for you) doesn't open Plans: it's not
  your plan to change. It opens a small dialog saying it's locked on {owner}'s plan, with "Sair deste
  escalão" (the same password step). The leave endpoint accepts a locked age group. A locked card of
  **your own** space opens Plans, as the design says.
- **The lock strip's copy** has no reason from the server (it sends `locked` only, and the app mustn't
  work out plan rules). Own: "Bloqueado no plano {plan} · Ver planos" (today's `coach_home_locked` idea);
  shared: "Bloqueado no plano de {owner}". No server change for a reason.
- **An owner whose space has no age groups and who has none shared** (they deleted them all) sees the same
  two-choice page, titled "Ainda sem escalões" instead of the welcome, and **keeps the + button** (Import
  needs it). "Criar os meus escalões" opens the wizard into their existing space.

## Non-goals

- The offline strip ("Sem ligação · a mostrar dados guardados"): the app has no offline mode; left out.
- Options B and C of the Home order.
- Renaming the space or giving it an image (a later PR).
- Anything in the clubs app.
- Staff seeing a space's opponents list or a space screen (they don't, by the developer's rule).
- The age-group wizard itself and the import flow: reused as they are.

## Anti-goals

- A staff-only coach seeing any "create your space" prompt on Home (the reason for this redesign).
- The app deciding plan rules: locks, limits, who may leave stay the coach server's answers
  ([[feedback-plan-rules-backend]] in memory; TECHNICAL_DECISIONS on plans).

## Approaches

**Home's data.**
- **(a) Chosen:** the coach server's `GET /v1/spaces` adds, per age group, what `GET /v1/spaces/{id}`
  already computes — teams' names, next match, locked — as a new additive field on `SpaceAgeGroups`
  (for example `items: List<SpaceAgeGroup> = emptyList()`, reusing the details' `SpaceAgeGroup`). One call
  for Home; older apps ignore the field. Coach server only.
- (b) The app calls `/spaces/{id}` once per space: no server change, but N calls and a slower Home.
- (c) A new Home endpoint: duplicates (a).

**"O meu espaço".**
- **(a) Chosen:** reshape the existing `SpaceDetailsScreen`: drop its Escalões tab, add Definições next to
  Adversários, and move into Definições what `MySpaceScreen` shows the owner (name, image, plan card, delete),
  plus the age groups list and Import (moved from the old Escalões tab).
- (b) A new screen from scratch: rewrites working opponents / plan / delete code.

**Leaving.** The developer chose a per-age-group leave (option A) over moving "leave space" (B) or
dropping it (C).

## Decided "how"

- **Server, coach only:**
  - `GET /v1/spaces`: the per-age-group details above (built as `GetSpaceDetailsUseCase` builds them;
    share the code rather than copy it).
  - New `POST /v1/age-groups/{ageGroupId}/leave` with `{ currentPassword }` (the `LeaveSpaceRequest` shape):
    a staff member removes their own role on that age group, after `CurrentPasswordGuard`. Refused (403) to
    the space's owner and to anyone not on it. If it was their last age group in that space, their space
    membership goes too (no empty membership left behind). One transaction.
  - `POST /v1/spaces/{id}/leave` stays for older apps.
- **Shared model, additive:** `AgeGroupDetails.canLeaveAgeGroup: Boolean = false`, set true by the coach
  server for a staff member who isn't the space's owner. The clubs server never sets it (stays false).
  This is a change in `common` and in the shared age group details use case (told to the developer,
  2026-12-03). **In the clubs app nobody leaves an age group** — who is on each one is the club admins' and
  coordinators' decision (the developer); a clubs user can only leave the club. So the clubs server never
  sets the flag and has no leave-age-group endpoint.
- **App:**
  - Home's state groups age groups into the two sections in the view model (pure function, tested).
  - The new leave button and its password dialog live in the shared age group screen, behind
    `canLeaveAgeGroup`; on success it pops to the coach Home with a reload.
  - Navigation: Home's space-card routes go; the ☰ "O meu espaço" opens the reshaped space screen for the
    owner's space; the wizard's `onCreated` returns to Home with the new ids.
  - Every control from the shared components (PrimaryLoadingButton, SecondaryButton, SectionCard…); add a
    shared one where missing ([[feedback-reuse-components]]).
  - Strings in EN and PT; the PT copy as in the design.
- **Docs in the same PR:** TECHNICAL_DECISIONS (the coach Home section and §72-ish spaces notes),
  PROCESS_FLOWS (the leave-age-group use case and `/spaces`' new field), REQUIREMENTS (tick Home v2).

## Left to the builder

- Exact component split of the Home screen and the sheet / drawer composables.
- The skeleton's look beyond "the list's own layout".
- Where "Novo" ids are carried (route argument or savedStateHandle), and how long the mark stays (until
  Home is left or refreshed is fine).
- ⋮ menu details on Definições' age group rows beyond edit / delete (the "teams" item in the design note
  may open the age group's screen).
- Test split, following the project's habits (view-model and pure-function tests in commonTest unless
  they read resource strings: then jvmTest).
