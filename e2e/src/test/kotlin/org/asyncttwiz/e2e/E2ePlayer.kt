package org.asyncttwiz.e2e

import org.asyncttwiz.android.await
import android.app.Activity
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.android.AccountApi
import org.asyncttwiz.android.AccountEntry
import org.asyncttwiz.android.CardListSupportCheck
import org.asyncttwiz.android.LocalCardListSupport
import org.asyncttwiz.android.ActivityApi
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.android.AuthController
import org.asyncttwiz.android.DeckApi
import org.asyncttwiz.android.EngineGame
import org.asyncttwiz.android.EngineWorker
import org.asyncttwiz.android.GameConnectionMaintenance
import org.asyncttwiz.android.GameHeartbeatController
import org.asyncttwiz.android.LobbyApi
import org.asyncttwiz.android.LocalShownTexts
import org.asyncttwiz.android.LobbyController
import org.asyncttwiz.android.PodApi
import org.asyncttwiz.android.PodController
import org.asyncttwiz.android.ResetController
import org.asyncttwiz.android.SessionStore
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.android.SocketGameConnection
import org.asyncttwiz.android.StoredSession
import org.asyncttwiz.protocol.GameSummary
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.asyncttwiz.appui.AppPlatform

/**
 * One player's phone: the app's own code for a signed-in account, wired as [org.asyncttwiz.android.AuthViewModel] and
 * [org.asyncttwiz.android.MainActivity] wire it (account entry, lobby with its game socket and engine games, pods,
 * presence heartbeats, connection maintenance), its Compose UI ([AccountEntry], the app's whole signed-in screen) in an
 * activity of its own, and its network ([link]) to the real server. Two players run side by side in one Robolectric
 * JVM: they share the main thread and the engine thread, as two apps on one phone would share a CPU. The app's clock is
 * the main thread's (Robolectric's): it moves as the test lets the phones run ([E2e.run]), so a minute's grace passes
 * in a moment. [engineWorker] is where the game's engine work runs ([HeldWorker] holds what it shows).
 *
 * The finders ([node], [nodes]) look only at this player's windows (their activity, its dialogs and popups).
 */
internal class E2ePlayer(val account: TestAccount, private val compose: ComposeTestRule,
    val engineWorker: EngineWorker = EngineWorker.Background,
    setRepository: org.asyncttwiz.android.PodSetRepository? = null, withCatalog: Boolean = false,
    holdCatalog: Boolean = false,
    /** WEB-013: the app drawn in the desktop layout (the web client's, at the test's window size), else the phone's. */
    val desktop: Boolean = false) : AutoCloseable {
    val name: String get() = account.identity.username
    val id: String get() = account.id
    /** This phone's network: [NetworkLink.cut] it to drop the connection. */
    val link = NetworkLink(E2eStack.origin)
    /** [engineWorker] as the app gets it: what it hands the main thread (each board the table shows) can wait while a helper
     * tapping by itself taps ([onDecidedBoard]). */
    private val tapHold = TapHold(engineWorker)
    private val main = Handler(Looper.getMainLooper())
    private val post: (() -> Unit) -> Unit = { main.post(it) }
    private val workers = mutableListOf<ExecutorService>()
    private fun worker(name: String) = Executors.newSingleThreadExecutor { Thread(it, "${account.name}-$name").apply { isDaemon = true } }
        .also { workers += it }

    private class MemoryStore(token: String) : SessionStore {
        private var token: String? = token
        override fun load(): StoredSession = token?.let { StoredSession.Present(it) } ?: StoredSession.Empty
        override fun save(token: String) { this.token = token }
        override fun clear() { token = null }
    }

    val connection = HeadFirstConnection(SocketGameConnection(link.origin))
    val auth = AuthController(AccountApi(link.origin), MemoryStore(account.token), worker("account"), post = post)
    private fun authenticationRequired(token: String) = auth.authenticationRequired(token)
    val lobby = LobbyController(LobbyApi(link.origin, authenticationRequired = ::authenticationRequired), auth::sessionToken,
        worker("lobby"), post, openGame = { auth.push(ShellDestination.GAMES) }, gameConnection = connection,
        accountId = { auth.state.account?.accountId }, authenticationRequired = ::authenticationRequired,
        deckApi = DeckApi(link.origin, authenticationRequired = ::authenticationRequired),
        accountOrigin = link.origin, podApi = PodApi(link.origin, authenticationRequired = ::authenticationRequired),
        clock = { android.os.SystemClock.uptimeMillis() }, engineWorker = tapHold,
        // STK-062: the cards the phone names for the engine come from its card records, as the app's do ([withCatalog])
        namedCards = org.asyncttwiz.protocol.game.NamedCards { name ->
            catalog?.let { records -> org.asyncttwiz.android.CatalogNamedCards { records.repository }.definition(name) } })
    /** Holds the card catalog's download until the test lets it through ([holdCatalog]). */
    val catalogGate = java.util.concurrent.CountDownLatch(if (holdCatalog) 1 else 0)
    private val catalogDirectory = if (withCatalog) kotlin.io.path.createTempDirectory("e2e-catalog-${account.name}").toFile() else null
    /** The phone's card records, only when a test asks for them ([withCatalog]): the test server's card catalog (the test
     * cards'), checked against the checksum it is built with and installed as the app does (LOB-091). */
    val catalog: org.asyncttwiz.android.CatalogViewModel? = catalogDirectory?.let { directory ->
        val repository = org.asyncttwiz.storage.CatalogRepository(directory) { app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver("jdbc:sqlite:${it.absolutePath}") }
        val source = object : org.asyncttwiz.storage.CatalogSource {
            val real = org.asyncttwiz.storage.HttpCatalogSource(link.origin)
            override fun current() = real.current()
            override fun download(checksum: String, output: java.io.OutputStream, progress: (Long) -> Unit) {
                check(catalogGate.await(2, java.util.concurrent.TimeUnit.MINUTES)) { "The test never let the card catalog through" }
                real.download(checksum, output, progress)
            }
        }
        org.asyncttwiz.android.CatalogViewModel(
            org.asyncttwiz.android.CatalogController(directory, repository, { source }, E2eStack.catalogChecksum, worker("catalog"), post,
                retryPause = 0))
    }
    val pods = PodController(PodApi(link.origin, authenticationRequired = ::authenticationRequired),
        DeckApi(link.origin, authenticationRequired = ::authenticationRequired), auth::sessionToken, worker("pods"), post,
        setRepository = setRepository ?: catalog?.let { records -> org.asyncttwiz.android.StoredPodSets { records.repository } },
        // DRF-069: marks and unconfirmed choices saved on the server, as the app's (AuthViewModel)
        marksScheduler = org.asyncttwiz.appui.newSingleThreadScheduler("${account.name}-pod-marks", daemon = true).let { schedule ->
            org.asyncttwiz.android.PodMarksScheduler { delay, task -> schedule(delay, task) }
        },
        // DRF-252: the draft filter's rarities from the phone's card records, as the app's (AuthViewModel); DRF-312: the bot
        // debug view's card ratings
        filters = catalog?.let { records ->
            val reader = worker("pod-filter")
            org.asyncttwiz.android.PodCardFilters({ ids ->
                org.asyncttwiz.android.podFilterPrintings(ids, records.repository::cards, records.repository::searchData)
            }, reader, post, reader::shutdown, { code -> records.repository.botRatings(code) })
        } ?: org.asyncttwiz.android.PodCardFilters())
    private val reset = ResetController(AccountApi(link.origin), "", worker("reset"), succeeded = {}, post = post)
    /** The deck screens, on the phone once a test asks for them ([decksShown]): without card records ([withCatalog]) the
     * editor works on a saved deck's own cards; with them it looks a list up in them, as the app does. */
    val decks = org.asyncttwiz.android.DeckLibraryController(DeckApi(link.origin, authenticationRequired = ::authenticationRequired),
        auth::sessionToken, worker("decks"), post)
    /** Where saved decks' and cubes' cards come from (owner 2026-11-10): the phone's card records, or without them
     * ([withCatalog]) the test cards' catalog as they would hold it. */
    val cardRecords: org.asyncttwiz.android.SavedCardRecords = catalog?.let { records ->
        org.asyncttwiz.android.SavedCardRecords { ids -> org.asyncttwiz.android.SavedCardFaces(records.repository.cards(ids), records.repository.metadata()) }
    } ?: org.asyncttwiz.android.SavedCardRecords { ids ->
        org.asyncttwiz.android.SavedCardFaces(ids.mapNotNull { id -> TestCatalog.faces(id)?.let { id to it } }.toMap(), TestCatalog.metadata)
    }
    val deckImport = org.asyncttwiz.android.DeckImportController({ text ->
        checkNotNull(catalog) { "No card records on this phone" }.controller.deckResolver().resolve(text)
    }, worker("deck-import"), post).apply {
        connectSave(DeckApi(link.origin, authenticationRequired = ::authenticationRequired), auth::sessionToken, saved = {
            auth.push(ShellDestination.DECKS); decks.open(it.deck.id)
        })
    }
    init {
        decks.cardRecords = cardRecords; deckImport.cardRecords = cardRecords; lobby.cardRecords = cardRecords; pods.cardRecords = cardRecords
        // DRF-181: as the app (AuthViewModel), a confirmed deck submit releases the pod's challenges waiting for it at once
        pods.onDeckSubmitted = lobby::podDeckSubmitted
        // The editor's card search reads the phone's card records, as the app's does (AuthViewModel)
        catalog?.let { records ->
            deckImport.search.source = { query, cursor -> records.repository.searchCards(query, cursor) }
            deckImport.search.cardData = { records.repository.searchData(it) }
        }
    }
    var decksShown by mutableStateOf(false)
    internal val heartbeat = GameHeartbeatController({ token, presence ->
        runBlocking { ActivityApi(link.origin).use { it.heartbeat(token, presence) } }
    }) { token, presence -> auth.sessionToken() == token && lobby.heartbeat(presence) }
    /** LOB-243: the pod (or Pods list) open in front, told to the server as MainActivity does. */
    internal val podSeen = org.asyncttwiz.android.PodSeenReporter({ token, seen ->
        ActivityApi(link.origin).use { it.seen(token, seen) }
    })
    private val maintenance = GameConnectionMaintenance({ true }, {
        auth.foreground()
        if (auth.state.account != null) lobby.sync()
    }, org.asyncttwiz.android.mainLooperDelayed, lobby::tick)

    /** Whether the app is in the foreground (MainActivity resumed): away, it says it left the game, as onPause does. */
    var foreground by mutableStateOf(true)
        private set
    private lateinit var controller: ActivityController<ComponentActivity>
    val activity: ComponentActivity get() = controller.get()

    init { lobby.gameInput = heartbeat::input }

    /** The leak oracle on this phone's device (see [LeakWatch]). */
    val leaks = LeakWatch(this)

    /**
     * Every short-lived text this phone's screen showed, in order, as it appeared (the app's [LocalShownTexts]: table
     * notes, refusals' messages, the event text and its warning flash): a test reads them here, never missing one its
     * skippable clock ran past.
     */
    val shownTexts = mutableListOf<String>()
    /** SYS-085: whether the screen last asked for the table edge to edge (MainActivity's display cutout mode). */
    var edgeToEdge = false
        private set
    /** SYS-079: whether the screen last said the game table is shown (MainActivity sets the navigation bar by it). */
    var tableShown = false
        private set
    /** SYS-210: whether the screen last said "Hide navigation buttons" is on. */
    var hidesNavigation = false
        private set
    /** SYS-079, SYS-210: whether this phone's (button navigation) game table shows the navigation bar, as MainActivity sets it. */
    val navigationBarOnTable: Boolean get() = tableShown && !hidesNavigation

    /** Whether the screen showed a short-lived text containing [text] ([shownTexts]). */
    fun told(text: String): Boolean = shownTexts.any { text in it }

    /** Whether the screen showed SYS-012, SYS-138, SYS-139's refusal note ("That wasn't taken: ...") or a refused action's shake. */
    val refusalSeen: Boolean get() = told("wasn't taken") || told(org.asyncttwiz.android.REFUSAL_SHAKEN)

    private var onceAt = -1L

    /** Runs [action] once per board shown (a tap inside a wait's loop that mustn't repeat before the board changes), once
     * that board is the newest for a tap ([currentForTap]). */
    fun once(action: () -> Unit) {
        val version = game?.shown?.version ?: return
        // A board that moved on before the action's tap (its looks at the screen let the next board in): the next round looks
        // at the new one, as a person would before tapping
        if (version != onceAt && currentForTap() && onDecidedBoard(version, action)) onceAt = version
    }

    /** The board version the running action of a helper tapping by itself was decided on ([onDecidedBoard]), until its tap. */
    private var decidedAt: Long? = null

    /** A tap of a helper tapping by itself ([onDecidedBoard]) found the board moved on from the one it was decided on. */
    internal class BoardMoved(decided: Long, now: Long?) : RuntimeException("the board moved on ($decided to $now) before the tap")

    /**
     * Runs [action], decided on the board [version], so that its tap ([tapDecided]) lands on that board or not at all. The
     * action's looks at the screen (each waits for the screen to be idle, running what is due on the main thread) and the main
     * button's guard against a quick second tap (moving the clock on) can let a newer board in after the helper checked the
     * board was the newest ([currentForTap]): its tap then hit the newer board's control, an action meant for the board before
     * (TurnBannerTest, 2026-11-20: Bob's tap meant for a stop in his playback took the next board's "To combat", passing his
     * Main 1). Whether the action ran to its end (false: the board moved on, its tap not made).
     */
    fun onDecidedBoard(version: Long, action: () -> Unit): Boolean {
        decidedAt = version
        return try { action(); true } catch (_: BoardMoved) { false } finally { decidedAt = null }
    }

    /**
     * Makes [tap] (a click or press on this player's screen): inside [onDecidedBoard] the first one only if the board shown is
     * still the one decided on, what was due on the main thread let in first; the boards the engine hands the main thread
     * meanwhile wait until the tap is made ([TapHold]), so none comes between that check and the tap. Elsewhere at once.
     */
    fun tapDecided(tap: () -> Unit) {
        val decided = decidedAt ?: return tap()
        decidedAt = null
        compose.waitForIdle()
        tapHold.holding {
            val now = game?.shown?.version
            if (now != decided) throw BoardMoved(decided, now)
            tap()
        }
    }

    /**
     * [current] for a helper that taps by itself ([once], [playAlong]), the Automatum worker's queued work let in first
     * ([automatumDone]): whether the board shown when this is called is still the newest. A board that changed meanwhile is
     * not, so the caller looks at the new one (and its own conditions on it) before tapping anything.
     */
    fun currentForTap(): Boolean {
        val before = game?.shown?.version ?: return false
        automatumDone()
        return game?.shown?.version == before && current()
    }

    /**
     * Whether the board on the screen is the newest one of the game: the engine thread's queued work done (an own
     * action's follow-up, the server's events the main thread handed it) and every board it published taken in by the
     * main thread, none of them newer. A tap on a board the engine thread has already moved on from is not taken
     * (SYS-011, SYS-137, SYS-012, SYS-138's "That wasn't taken: the game moved on first"), as a person's tap on a board just replaced: a
     * helper that taps by itself waits for this rather than tapping a board on its way out.
     */
    fun current(): Boolean {
        val before = game?.shown?.version ?: return false
        // Twice: the main thread's handing on of a server event queues engine work that publishes in turn
        repeat(2) {
            engine { }
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        return game?.shown?.version == before
    }

    /**
     * Waits until the Automatum worker ([org.asyncttwiz.android.AutomatumWork.Background], shared by both phones) has done
     * what was queued on it and the main thread has taken its results in (each result is handed to the main thread in turn).
     * A press whose step runs there (the main button's declaration of attackers or blockers, a shared flow's step) reaches
     * the device only once its result is back on the main thread: until then [current] holds on the board before it, and a
     * helper tapping by itself ([once], [playAlong]) tapped the press's own board as the device went on past it (CombatBandTest
     * in a full e2e run, 2026-11-20: Bob's pass right after his block wasn't taken, "That wasn't taken: the game moved on first").
     */
    private fun automatumDone() {
        var done = false
        org.asyncttwiz.android.AutomatumWork.Background.run({ }) { done = true }
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60)
        while (!done) {
            check(System.nanoTime() < deadline) { "The Automatum worker didn't finish its queued work within 60 s" }
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!done) java.util.concurrent.locks.LockSupport.parkNanos(200_000)
        }
    }

    /** The board version [playAlong] last acted on. */
    internal var alongAt = -1L

    /** The app's card list check (MainActivity provides it): the test cards' definitions parsed as the device does (for
     * Stats' mana sources), every test card supported as the card catalog would mark them. */
    private val cardListSupport = CardListSupportCheck({ cards -> cards.associate { card ->
        val parsed = org.asyncttwiz.protocol.game.GameCards.parse(card.definition)
        card.digest to (parsed.definition?.let { org.asyncttwiz.storage.ParsedCard.Read(it, parsed.manualAbilities) }
            ?: org.asyncttwiz.storage.ParsedCard.Unreadable(parsed.problem.orEmpty()))
    } }, { emptySet() })

    /** Starts the app's screen: signed in (the saved session), on the main menu. */
    fun launch() {
        // With card records the app offers the avatar chooser at a first sign-in (LOB-011): these accounts had theirs
        if (catalog != null) org.asyncttwiz.android.AvatarPromptMemory(AppPlatform.current).shown(account.id)
        catalog?.foreground()
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        activity.setContent {
            MaterialTheme {
                val state = auth.state
                val token = auth.sessionToken()
                val game = lobby.state.selected.takeIf { state.destination == ShellDestination.GAMES }
                val shown = foreground
                // As MainActivity: the pod (or Pods list) open in front, at its last change (LOB-243)
                val podScreen = org.asyncttwiz.android.ActivityScreen.of(state.destination, lobby.state.selected, pods.state)
                val podVersion = org.asyncttwiz.android.podSeenVersion(podScreen, pods.state)
                SideEffect {
                    heartbeat.display(game?.takeIf { shown }, token)
                    podSeen.display(podScreen, podVersion, token, shown)
                }
                CompositionLocalProvider(LocalShownTexts provides { text: String -> shownTexts += text },
                    LocalCardListSupport provides cardListSupport,
                    // SYS-079: a phone with button navigation, as MainActivity tells it
                    org.asyncttwiz.android.LocalSystemNavigation provides org.asyncttwiz.android.SystemNavigation.Buttons) {
                    Surface(Modifier.fillMaxSize()) { AccountEntry(auth, reset, catalog = catalog, lobby = lobby, pods = pods,
                        deckImport = deckImport.takeIf { decksShown }, decks = decks.takeIf { decksShown },
                        tableEdgeToEdge = { edgeToEdge = it }, tableShown = { tableShown = it }, tableHidesNavigation = { hidesNavigation = it },
                        layout = if (desktop) org.asyncttwiz.android.AppLayout.Desktop else org.asyncttwiz.android.rememberAppLayout()) }
                }
            }
        }
    }

    // ---- What the player does outside the screen

    /** The player leaves the app (MainActivity.onPause/onStop): the game's presence says they left, the lists pause. */
    fun away() {
        foreground = false
        lobby.background()
        heartbeat.display(null, null)
        controller.pause().stop()
    }

    /** The player comes back to the app (MainActivity.onResume). */
    fun back() {
        link.restore()
        controller.restart().resume()
        foreground = true
        auth.foreground()
        lobby.foreground()
    }

    // ---- The keyboard (the desktop layout's, WEB-031): the page's keys as the browser hands them to the app

    private var keyTime = 0L
    /** The modifier keys this player holds down on the page, which every key event carries as a browser's does. */
    private val modifiersHeld = HashSet<String>()

    /** The page's key [name] ("t", " ", "Alt", "?") goes down ([down]) or up, with [shift] / [ctrl] held (and the modifiers
     * held down before, as the browser says them); [textField]: a text field has the keyboard; [at]: its time (ms, compared
     * only with other keys'), else the phone's clock. Whether the app took it. */
    fun key(name: String, down: Boolean, shift: Boolean = false, ctrl: Boolean = false, at: Long? = null, textField: Boolean = false): Boolean {
        keyTime = at ?: maxOf(keyTime + 1, android.os.SystemClock.uptimeMillis())
        if (name in listOf("Alt", "Shift", "Control", "Meta")) { if (down) modifiersHeld += name else modifiersHeld -= name }
        return org.asyncttwiz.android.DesktopKeyboard.dispatch(org.asyncttwiz.android.DesktopKey(name, down, keyTime,
            alt = "Alt" in modifiersHeld, shift = shift || "Shift" in modifiersHeld, ctrl = ctrl || "Control" in modifiersHeld,
            meta = "Meta" in modifiersHeld, textField = textField))
    }

    /** WEB-025, WEB-087 (prod report 96PB2X): the key [name] is let go where the page never hears it (Alt+Tab to another window, the
     * browser's own menu): no key-up reaches the app, and the browser's later events no longer carry it. */
    fun keyUpLost(name: String) { modifiersHeld -= name }

    /** WEB-025, WEB-087: the page's window loses the focus (or the page is hidden), as the browser tells it. */
    fun windowLostFocus() = org.asyncttwiz.android.DesktopKeyboard.focusLost("the window lost the focus")

    /** The page's key [name] pressed and released (a tap of it), with [shift] / [ctrl] held. Not named `press`: a member
     * hides a test's own `E2ePlayer.press` extension (MoveColourTest's taps became keys nobody took). */
    fun pressKey(name: String, shift: Boolean = false, ctrl: Boolean = false) {
        if (shift) key("Shift", true, shift = true)
        key(name, true, shift, ctrl)
        key(name, false, shift, ctrl)
        if (shift) key("Shift", false)
    }

    // ---- The screen

    /** Nodes in this player's windows only. */
    private val mine = SemanticsMatcher("in ${account.name}'s app") { node ->
        var context = (node.root as? ViewRootForTest)?.view?.context
        while (context is ContextWrapper && context !is Activity) context = context.baseContext
        context === activity
    }

    fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction = compose.onNode(matcher and mine, useUnmergedTree = true)
    fun nodes(matcher: SemanticsMatcher): SemanticsNodeInteractionCollection = compose.onAllNodes(matcher and mine, useUnmergedTree = true)
    fun text(text: String, substring: Boolean = false) = node(hasText(text, substring = substring))
    fun described(description: String, substring: Boolean = false) = node(hasContentDescription(description, substring = substring))
    fun tagged(tag: String) = node(hasTestTag(tag))
    fun shows(matcher: SemanticsMatcher) = nodes(matcher).fetchSemanticsNodes().isNotEmpty()
    fun showsText(text: String, substring: Boolean = false) = shows(hasText(text, substring = substring))

    /** What this player's screen shows, as text (for failure messages). */
    fun screen(): String = runCatching { nodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
        .mapNotNull { n -> (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString { it.text }
            ?: n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString())?.takeIf(String::isNotBlank) }
        .joinToString(" | ") }.getOrElse { "(screen unavailable: $it)" }

    // ---- The game

    /** The game open on this phone's table (its engine game: the app's own state, for assertions). */
    val game: EngineGame? get() = lobby.engineGame()?.also { last = it }

    /** The phone asks the server for its open game's head, from the revision it holds, as it does when a heartbeat's summary
     * is past the revisions it received (GameSession.askHead): the revisions after it, then the head. */
    fun askHead() {
        val open = game ?: return
        connection.send(org.asyncttwiz.protocol.SubscribeGame(open.gameId, open.revision ?: "0", engine = true))
    }

    /** The last game the table had open (still readable after it ended and the table let it go). */
    var last: EngineGame? = null
        private set

    /** Opens [summary] from the main menu's Games list, as the player does. */
    fun openGame(summary: GameSummary, e2e: E2e) {
        e2e.waitUntil("$name's menu") { shows(hasTestTag("menu-GAMES")) }
        tagged("menu-GAMES").performClick()
        // The Games screen drawn, the Menu gone: the Menu lists the game too (its quick continue), and inside
        // [E2e.clockInStep] no frame need have run since the tap. A click on the Menu's row then met the frame its own
        // injection ran, which put the Games screen in its place and cancelled the press: the game never opened
        // (FingerKeyLetGoTest, full e2e runs 2026-11-16)
        e2e.waitUntil("$name's Games screen") { shows(hasTestTag("new-game")) && !shows(hasTestTag("menu-GAMES")) }
        e2e.waitUntil("$name's game in the Games list") { shows(hasText(summary.gameName)) }
        // In landscape the side menu lists the game too (LOB-018): the Games list's row is the last
        nodes(hasText(summary.gameName)).onLast().performScrollTo().performClick()
        e2e.waitUntil("$name's table") { game?.shown != null }
    }

    /**
     * The player taps a game notification (LOB-078), as the app takes it: MainActivity keeps the notification's route
     * until the signed-in session is restored, then AuthViewModel.openActivity goes to the Games screen and opens the
     * game ([LobbyController.openNotified]). With the app in the background, call [back] first (the activity resumes
     * before the route is taken); after [E2e.restart], this is the cold start a notification makes.
     */
    fun openFromNotification(gameId: String, e2e: E2e) {
        fun signedIn() = auth.state.account != null && !auth.state.restoring && !auth.state.busy
        if (!signedIn()) e2e.waitUntil("$name signed in") { signedIn() }
        auth.navigate(ShellDestination.GAMES)
        lobby.openNotified(gameId)
        e2e.waitUntil("$name's table") { game?.shown != null }
    }

    /** This player's screen as it is drawn now (window coordinates, 1 px per dp at the tests' mdpi). */
    fun picture(): android.graphics.Bitmap {
        val view = activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    /** Failure evidence: this player's screen (picture and semantics tree) and the app's log. */
    fun evidence(dir: File) {
        dir.mkdirs()
        runCatching {
            val view = activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File(dir, "${account.name}.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        runCatching { File(dir, "${account.name}-tree.txt").writeText(nodes(SemanticsMatcher("any") { true }).printToString()) }
        runCatching { File(dir, "${account.name}-screen.txt").writeText(screen()) }
        // What the device did (its record, as a problem report's bundle holds it) and every short-lived text it showed
        runCatching {
            val open = game ?: last
            val line = open?.let { g -> engineWorker.await { g.device.session.let { s -> s.events.takeLast(60) + s.pending } } }.orEmpty()
                .joinToString("\n") { e -> "${e.id.take(8)} on ${e.parentId.take(8)} by ${e.author.take(8)}${if (e.assumed != null) " (assumed)" else ""}: " +
                    e.engine?.steps?.mapNotNull { it.input }?.joinToString().orEmpty() + if (e.table.isNotEmpty()) " table ${e.table.map { it::class.simpleName }}" else "" }
            File(dir, "${account.name}-device.txt").writeText(open?.repro()?.log.orEmpty().joinToString("\n") + "\n\n-- line (last 60, then pending)\n" + line)
        }
        runCatching { File(dir, "${account.name}-shown.txt").writeText(shownTexts.joinToString("\n")) }
    }

    override fun close() {
        runCatching { maintenance.close() }
        runCatching { heartbeat.close() }
        runCatching { podSeen.close() }
        runCatching { controller.pause().stop().destroy() }
        runCatching { lobby.close() }
        runCatching { pods.close() }
        runCatching { catalog?.controller?.close() }
        workers.forEach { it.shutdownNow() }
        link.close()
        catalogDirectory?.deleteRecursively()
    }

    companion object {
        fun log(): String = AppLog.text()
    }
}

/**
 * The phone's socket, which can stage a head overtaking revisions on their way (a head is read as soon as asked for, a
 * revision published up to a moment after its commit): from [holdRevisions], its game's revisions wait here until a head with
 * engine state has been handed on; then they follow, in order, and [overtaken] says so. It can also stop the revisions right
 * after one ([holdRevisionsAfter]) until [releaseRevisions]: the other phone's events sent together reaching this one apart.
 */
internal class HeadFirstConnection(private val real: org.asyncttwiz.android.GameConnection) : org.asyncttwiz.android.GameConnection by real {
    private val held = mutableListOf<org.asyncttwiz.protocol.GameRevision>()
    private var holding = false
    @Volatile var overtaken = false
        private set

    /** Whether a head without engine state (a summary head: an ended play's, say) also lets the held revisions follow. */
    private var anyHead = false

    /** From now, the game's revisions wait here until a head with engine state has been handed on ([anyHead]: any head,
     * a summary head too, as the one of a play that has just ended), then follow it. [releasing]: whether a head handed on now
     * lets them follow (a head the app asks for by itself before, as when a list read shows the revisions it lacks, is
     * handed on and the revisions keep waiting). With [heads] those earlier heads wait too (the app's fallback would load the
     * game from one, learning what the held revisions hold) and are dropped once a releasing head comes: it is newer. */
    @Synchronized fun holdRevisions(anyHead: Boolean = false, heads: Boolean = false, releasing: () -> Boolean = { true }) {
        holding = true; overtaken = false; this.anyHead = anyHead; this.releasing = releasing; holdHeads = heads
    }

    private var releasing: () -> Boolean = { true }
    private var holdHeads = false
    /** The heads [holdRevisions] with heads held back so far (dropped when the revisions follow a newer head). */
    @Volatile var headsHeld = 0
        private set

    private var holdAfter: ((org.asyncttwiz.protocol.GameRevision) -> Boolean)? = null
    private var listener: org.asyncttwiz.android.GameConnection.Listener? = null

    /** The newest revision handed on ([org.asyncttwiz.protocol.GameWire.ordinal]). */
    private var newest = -1L
    private var newestWithEvent: org.asyncttwiz.protocol.GameRevision? = null

    /** The newest revision with an event comes once more, as the server sends it again when the app asks for what it lacks. */
    fun resendNewest() = handOn(checkNotNull(newestWithEvent) { "no revision with an event yet" }, listener!!)

    /** The first revision from now that [first] matches is handed on; the revisions after it wait here until
     * [releaseRevisions]. Only a revision newer than those handed on before counts: the server sends some again when the app
     * asks for them (a list read ahead of the table), and one of those held what the test waited for (full verify 2027-01-01). */
    @Synchronized fun holdRevisionsAfter(first: (org.asyncttwiz.protocol.GameRevision) -> Boolean) { holdAfter = first }

    private var afterHeld = false

    /** Hands on what [holdRevisionsAfter] held, in order, and lets the next ones through. */
    @Synchronized fun releaseRevisions() {
        holdAfter = null
        if (!afterHeld) return
        afterHeld = false; holding = false
        held.forEach { newer(it); listener?.message(it) }
        held.clear()
    }

    override fun connect(token: String, listener: org.asyncttwiz.android.GameConnection.Listener) =
        real.connect(token, object : org.asyncttwiz.android.GameConnection.Listener {
            init { synchronized(this@HeadFirstConnection) { this@HeadFirstConnection.listener = listener } }
            override fun opened() = listener.opened()
            override fun disconnected(unauthorized: Boolean) = listener.disconnected(unauthorized)
            override fun disconnected(unauthorized: Boolean, cause: String) = listener.disconnected(unauthorized, cause)
            override fun message(message: org.asyncttwiz.protocol.GameServerMessage) = handOn(message, listener)
        })

    @Synchronized private fun handOn(message: org.asyncttwiz.protocol.GameServerMessage, listener: org.asyncttwiz.android.GameConnection.Listener) {
        if (holding && message is org.asyncttwiz.protocol.GameRevision) { held += message; return }
        if (holding && holdHeads && message is org.asyncttwiz.protocol.GameHead && !releasing()) { headsHeld++; return }
        listener.message(message)
        if (message is org.asyncttwiz.protocol.GameRevision && newer(message) && holdAfter?.invoke(message) == true) {
            holdAfter = null; holding = true; afterHeld = true
        }
        if (holding && !afterHeld && message is org.asyncttwiz.protocol.GameHead && (message.engine != null || anyHead) && releasing()) {
            holding = false
            holdHeads = false
            held.forEach { newer(it); listener.message(it) }
            held.clear()
            overtaken = true
        }
    }

    /** Whether [revision], handed on now, is newer than every one before it (not one sent again). */
    private fun newer(revision: org.asyncttwiz.protocol.GameRevision): Boolean {
        val at = org.asyncttwiz.protocol.GameWire.ordinal(revision.resultRevision)
        if (at <= newest) return false
        newest = at
        if (revision.engineEvent != null) newestWithEvent = revision
        return true
    }
}
