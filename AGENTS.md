# Async Tabletop Wizards — agent guide

Two-player asynchronous MTG games on Android (Kotlin, Compose) and in a desktop
browser (Kotlin/Wasm, the same shared Compose UI), with a Spring Boot + PostgreSQL
server. Every game is played by the rules: the Arcanum Automatum engine works out
the board, casts, resolves and triggers, and asks the players only for decisions;
nothing is changed by hand (SYS-001, SYS-069).

## Goal right now

Finish the Android and desktop web clients (see `docs/roadmap.md`) without
breaking what already works; alongside it, the Arcanum Automatum rules libraries
(see below). Do not build features outside the task you were given (bugs you find
on the way: see "Protecting existing features").

## Where things are

| Path | What |
| --- | --- |
| `core/`, `protocol/` | Kotlin Multiplatform shared model, game commands/state, wire types |
| `client-storage/` | Client storage: shared models and logic, the Android SQLDelight implementation, catalog/art download |
| `app-ui/` | The shared Compose UI: the screens, for Android and the browser (Kotlin/Wasm) |
| `app-engine/` | The device's game on engine state (`EngineGame`), without UI; Android and the browser's engine worker |
| `automatum/` | ATW's mapping between its game state/actions and the Arcanum engine |
| `catalog/` | The card catalog: trimmed format, reader, card records (server and clients) |
| `androidApp/` | Android app shell (`org.asyncttwiz.android`): platform code, Android-only pieces, the unit/screenshot tests of the shared UI |
| `webApp/` | Desktop web client shell (Kotlin/Wasm) and its engine Web Worker (`webApp/engine`) |
| `server/` | Spring Boot server, Flyway migrations, jOOQ |
| `e2e/` | End-to-end tests: feature flows and every owner-reported app bug (see Rules) |
| `arcanum-api/`, `arcanum-parser/`, `arcanum-engine/` | Arcanum Automatum: generic MTG rules libraries (card definitions, oracle-text parser, engine); spec `docs/specs/arcanum-automatum.md` |
| `arcanum-tools/` | JVM developer tools for Arcanum (oracle-text pattern frequencies, supported-set check) |
| `docs/features/` | **Feature catalog**: every current behaviour, one short fact per line, with IDs (`TBL-012`); files by feature, see its README |
| `docs/roadmap.md` | Long-term product direction |
| `docs/backlog.md` | Approved changes not built yet; an item you build is deleted there in the same commit |
| `docs/specs/` | Specs of larger approved changes not built yet; deleted once built |

Read the catalog files your task touches before changing code. Read only the
spec sections your task needs. A spec you are building describes the agreed
change, so where it and the catalog disagree, the spec wins for that change and
you update the catalog to match; everywhere else the catalog wins.

## Protecting existing features

- Every catalog entry is a feature the owner wants kept. A task changes or
  removes an entry only when the task names that behaviour. If your work would
  change any other entry, stop and ask instead of choosing.
- Your task describes the changes agreed with the owner. Use the catalog as the
  reference for current behaviour and update the entries the change touches (or
  add new ones) yourself, following the agreed direction, in the same commit as
  the code. The owner reviews catalog changes after implementation, before release.
- If you must decide something the agreed direction doesn't cover: when a
  player would notice the choice (what is shown, said, allowed, or how it
  feels), ask the owner before building it; the owner prefers an unnecessary
  question to a silent change. Choices no player would notice: take the plainest
  option and list it under "choices made" in your final reply.
- Bugs you find on the way are fixed, not just reported, when the right
  behaviour is not in doubt: missing or placeholder text, a crash, a rules
  error, a refusal or freeze with no reason, or the app not doing what its
  catalog entry says (a regression). Fix it in your task with a test (citing the
  entry if there is one), leave the entry as it is, and list it under "fixed
  along the way" in your final reply. Report it instead when the fix is large or
  touches another worker's area. Never fix anything silently.
- If the app and an entry differ and it is not clear which is right (the entry
  may be outdated, or the app may have changed on purpose), don't reword the
  entry to match the app or the app to match the entry: report it and let the
  owner decide. When unsure whether something is a bug or a choice, ask.
- Tests that protect an entry mention its ID in the test name or a comment
  above it (`// TBL-012`). Changing or deleting such a test requires the entry
  to change in the same commit.
- Screenshot tests compare against committed images in
  `androidApp/src/test/screenshots/`. You may re-record them freely
  (`./scripts/gradle.sh :androidApp:testDebugUnitTest
  -Pscreenshots=record --tests <Class>`); list the changed images in your final
  reply. Every
  committed screenshot is captured with the `captureShot` caption helper; its
  caption says in one plain sentence what the picture shows and how the test got there.
  New Automatum UI gets an entry (one representative screenshot) in
  `androidApp/src/test/screenshots/gallery.tsv`, the list `scripts/aa-gallery.sh` builds the gallery page from.
- Changed catalog entries block releases until the owner has reviewed them
  (`scripts/review.sh catalog`). Only the owner approves: never run
  `scripts/review.sh approve` or move the `catalog-approved` tag yourself.
  Changed screenshots are reviewed by the owner in the gallery
  (`scripts/aa-gallery.sh`); never move its `gallery-reviewed` tag yourself.
  Items meant to be seen as a sequence share a name in gallery.tsv's sixth column.

## Arcanum libraries

- Generic MTG code with no ATW knowledge: they never depend on ATW modules
  (`verifyModuleBoundaries`), and ATW uses them only through an integration the
  owner approves per phase.
- Each library keeps KDoc on its public API and a short `README.md` describing its
  interface and status, kept current (an exception to the no-documentation rule).
- One pinned Comprehensive Rules version, `ComprehensiveRules.EFFECTIVE_DATE` in
  `arcanum-api`. Tests that encode a rule cite its number in that version in the
  test name or a comment above it (`// CR 613.4c`). Such a test changes only when
  the pin moves and that rule changed, when it encoded the rule wrongly (owner,
  2026-11-10: anything not according to the rules is fixed without asking; name
  each such test and why in your final reply), or when the owner decides.
- Test cards are invented: our own names and costs with wording copied from real
  oracle templates or merged from several cards. Never commit real card data,
  MTGJSON files or the rules text; tools read them from local files.
- The parser grows one wording group at a time, decided together with the owner,
  except in set work, which adds the wordings its set's cards need.
- Adding a set ("set work"): follow `arcanum-tools/set-work/README.md`; its worker
  brief, prompts and techniques are beside it (an owner-approved exception to the
  no-process-documentation rule). Engine code must be right for 3+ players, and anything
  found that isn't according to the rules is fixed, whichever set it's in.

## Rules

- Cards shown anywhere in the UI (panels, dialogs, pickers, lists) are drawn as cards: small cards a hold
  inspects, as on the battlefield, never text rows with a thumbnail or a card name. Buttons are icons or
  icon+text; an icon-only button says what it does when held.
- Shared game/lobby/history state is server-authoritative; the client sends
  requests and may show provisional prediction. Only personal UI (camera,
  selection, open menus, review cursor) is purely local.
- Write production code and proportionate tests (unit/integration for logic,
  server tests for endpoints). **Do not** write reports, evidence files, JSON
  ledgers, coverage maps or process documentation. The feature catalog and the
  build checks that guard it are the exception.
- Do not edit files outside your task's scope; do not refactor unrelated code.
- Build/test with `./scripts/gradle.sh <tasks>` (wraps gradlew for WSL). Useful
  tasks: `:protocol:jvmTest`, `:core:jvmTest`, `:client-storage:test`,
  `:server:test`, `:androidApp:testDebugUnitTest`, `:androidApp:assembleDebug`,
  `:app-engine:test`, `:app-ui:test`,
  `:arcanum-parser:jvmTest`, `:arcanum-engine:jvmTest`, `:arcanum-tools:test`, `:e2e:test` (slow, Docker;
  see End-to-end coverage).
  The shared UI's and the device engine's logic tests are common tests (`app-ui/src/commonTest`,
  `app-engine/src/commonTest`; the test boards both they and androidApp's tests use in `app-ui/src/testFixtures`): a test
  that needs no Android goes there, not into androidApp. `:app-ui:test` and `:app-engine:test` run them on the JVM;
  `:app-engine:wasmJsNodeTest` on Kotlin/Wasm in Node, and `:app-ui:wasmJsBrowserTest` in headless Chrome (Compose's Skia
  doesn't load in Node), with the browser-only code's own tests (`app-ui/src/wasmJsTest`: the game socket, storage,
  engine worker, sound) beside them.
  `wasmJsNodeTest` of `:core`, `:protocol`, `:automatum`, `:arcanum-api`, `:arcanum-parser` and `:arcanum-engine` runs their common tests on Kotlin/Wasm (Node); the engine's skips its three long random-game classes unless `-Parcanum.wasmLongGames=true` (about 8 more minutes). The Kotlin/Wasm test runs and `parseParity` belong to a release's final check only, which always includes them, the long games too (`scripts/full-verify.sh` on a `release/<version>` branch; owner, 2026-12-01 and 2027-01-02): no gate, set lane or master run has them.
  `:arcanum-tools:setSupport` checks every card of the supported sets (`supported-sets.txt`); it runs in master's rotating run, a release's final check and, for its one set, a set's close, and reads the pinned MTGJSON file (`catalog/pin.properties`; `scripts/catalog-pin.sh verify`), never committed: without it, it stops and says how to get it.
  `:arcanum-tools:parseParity` parses the same cards (and `supported-cards.txt`) on the JVM and on Kotlin/Wasm (Node) and fails listing each card that parses differently (the browser parses on the device); about 3 minutes; a release's final check only.
  `:androidApp:compileDebugAndroidTestKotlin` compiles the on-device tests (androidApp/src/androidTest), which nothing else builds; the merge gate runs it.
  After changing dependencies, write the locks twice: plain, and with the Firebase identifiers (`source scripts/lib/fcm.sh; atw_fcm_args ~/.config/atw-firebase/google-services-test.json org.asyncttwiz.android.test; ./scripts/gradle.sh resolveAndLockAll --write-locks "${fcm_args[@]}"`), or the Firebase test and release builds fail their locks.
  `AndroidRegexCheckTest` (in `:androidApp:testDebugUnitTest`) fails on regex braces Android's ICU rejects but the JVM accepts.
  While implementing, run the tasks relevant to what you changed. Master is checked by a rotating run while merges go
  on (owner, 2027-01-02): the coordinator keeps `scripts/master-verify.sh` running (one on the machine), which after
  every 4 merges (documentation-only ones aside) runs every JVM suite with the long random games, setSupport, the
  androidApp suite, the e2e smoke set and the e2e tests changed since on the newest master, in its own worktree, and writes
  what failed, and since which merge, to `~/projects/atw-cache/master-verify/`.
  A red master is acceptable (owner, 2027-01-02: a solo project; efficient use of time and resources matters more):
  merges never wait for green, and the run's failures are fixed in parallel while new work keeps merging. At the cut
  point the owner picks, a release branch is cut and made fully green there.
  `scripts/full-verify.sh <log folder> release/<version>`, a release's final check, runs all the tasks above plus the
  full e2e.
- **Merging to master:** master moves only through `scripts/merge-gate.sh <branch>`
  (set work: `arcanum-tools/set-work/bin/merge-to-master.sh`, which uses it). It
  merges the branch into master in a separate worktree, compiles everything there (main and test code of every
  module, androidApp, the web client), runs the JVM test classes the merge adds or changes, and moves
  master to exactly that tested merge only if all pass (documentation-only merges:
  the catalog check; `--light`: only the given `--extra` checks), then pushes master to origin. No whole suite, androidApp
  suite or e2e runs in a merge (owner, 2027-01-02): the rotating run covers them, so run what your change can break before
  you hand it over, and a set is done once a rotating run covers its close with no failure traced to that set. Workers never merge to master. A git hook refuses every other
  update of master (a plain merge, fast-forward or commit on master); enable it once
  per clone with `git config core.hooksPath "$(git rev-parse --show-toplevel)/.githooks"`
  in the main checkout. Emergency override, coordinator only:
  `ATW_MASTER_OVERRIDE=1 <git command>`.
- `checkFeatureCatalog` (before every test task) fails when an entry is cited by no
  test (except the shrinking list in `gradle/catalog-uncited-allowlist.txt`), and
  when fewer test files cite an entry than at the `catalog-approved` tag while the
  entry is unchanged.
- If a check fails, fix the cause. If the same failure persists after two real
  attempts, or the failure is environmental (network, Docker, emulator), stop
  and report it instead of retrying.
- **End-to-end coverage (owner rule, 2026-11-04):** every app problem the owner reports is reproduced by an
  end-to-end test in `e2e/` that fails before the fix, in the same commit as the fix; every new feature gets
  end-to-end coverage of its overall flow. Not every MTG combination needs one; the feature flows and every bug
  we've had do. E2E tests are slow: while implementing, run only your new or relevant ones. The full e2e run is
  a prod release gate: it runs when implementation slows down and nothing is queued, and a release needs a fully
  green run. One test: `./scripts/gradle.sh :e2e:test --tests '*CoreLoopTest*'` (a failure leaves both phones'
  screens and the app log in `e2e/build/e2e/failures/`). The two-emulator smoke (`scripts/smoke-emulators.sh`) is
  its short half on the shrunk build.
- **Logging with problem reports (owner rule, 2026-11-09):** whoever works on a problem report also adds log statements to all the code related to it, so the next report of that area explains itself. Logging here means what reaches the problem report (the app log, the Automatum log and bundle): check it does, and that the volume won't push out what matters. Hidden game information may be logged, cards in hand included: players can't easily read it, and the client is trusted anyway. Passwords, tokens and email addresses still never are. Undo, rewinds and the timeline are a recurring source of bugs, so log them fully: what was asked, from where to where, what was taken back or refused and why.
- Never weaken or delete a test just to make it pass. A test may change only
  when it encodes behaviour your task names (see "Protecting existing features").
- Exactly one version of the apps and server exists at a time: the server serves
  only the current app, and an older app only shows the update screen. Never add
  code, tests or docs that keep anything older working (older apps, older stored
  formats, older events or settings, version windows, fallback readers). A change
  that deletes or invalidates existing games (e.g. a new stored format) needs the
  owner's permission first.
- Every user-visible change gets a release note: one file per change,
  `release/notes/<YYYY-MM-DD>-<slug>.txt`, holding one line `1: <text>`,
  `2: <text>` or `3: <text>` (how important the change is to players, 1 the
  most; What's new lists them under Changes, the more important first), or
  `set: <full set name>` for a set Automatum newly supports (listed first,
  under New sets). Plain words a player understands, no technical terms.
  Internal-only work needs no note.
- Commit your work on your current branch with a descriptive message when done.
- **Push after every commit (owner rule, 2026-11-18):** origin is the backup (a
  broken disk lost unpushed work once), so every commit is pushed to origin at once
  (`git push -u origin HEAD`), on any branch, and so is every tag you create.
  Never force-push; the one exception is the owner's approval tags, which move:
  `scripts/review.sh approve` pushes `catalog-approved`, and whoever moves
  `gallery-reviewed` for the owner pushes it.
- Do not merge, rebase other branches or touch other worktrees.
- Finish with a short plain-text summary: what you built, what you tested, what
  is still missing or uncertain, and which catalog entries you added, changed or
  removed. No more than ~20 lines.
