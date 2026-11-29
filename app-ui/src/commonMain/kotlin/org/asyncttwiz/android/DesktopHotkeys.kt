package org.asyncttwiz.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.launch

// The desktop layout's hotkeys (WEB-031 to WEB-036): which key does what, rebindable and kept on
// the account (decision 23), and the hooks the screens act through. The phone layout and Android have none of it.

/**
 * A key with its modifiers, as the hotkeys name it: [key] is the key's name ("Space", a letter "A"–"Z", a digit, "ArrowLeft",
 * "Tab", "F2", or the character a symbol key types, "?" or "/"), [shift] and [ctrl] its modifiers (⌘ on a Mac counts as
 * Ctrl). Written as "Shift+Space", "Ctrl+Z", "T" ([text]) on the wire and in the settings.
 */
data class KeyChord(val key: String, val shift: Boolean = false, val ctrl: Boolean = false) {
    /** "Ctrl+Shift+Z" style: the wire form ([parse] reads it back). */
    val text: String get() = buildString {
        if (ctrl) append("Ctrl+")
        if (shift) append("Shift+")
        append(key)
    }

    /** What a person reads: "Shift+Space", "Ctrl+Z", "←". */
    val label: String get() = buildString {
        if (ctrl) append("Ctrl+")
        if (shift) append("Shift+")
        append(KEY_LABELS[key] ?: key)
    }

    companion object {
        private val KEY_LABELS = mapOf("ArrowLeft" to "←", "ArrowRight" to "→", "ArrowUp" to "↑", "ArrowDown" to "↓",
            "Escape" to "Esc", "PageUp" to "Page Up", "PageDown" to "Page Down", "Control" to "Ctrl", "Meta" to "⌘")

        /** The modifier keys alone: never a hotkey of their own (Alt and Shift are the finger key, WEB-024). */
        val MODIFIERS = setOf("Shift", "Control", "Alt", "Meta", "AltGraph", "CapsLock", "Fn", "OS", "Hyper", "Super")

        /** [text] ("Shift+G") read back; null when it names no key. */
        fun parse(text: String): KeyChord? {
            if (text.isEmpty()) return null
            var rest = text
            var ctrl = false
            var shift = false
            while (true) {
                if (rest.startsWith("Ctrl+") && rest.length > 5) { ctrl = true; rest = rest.removePrefix("Ctrl+") }
                else if (rest.startsWith("Shift+") && rest.length > 6) { shift = true; rest = rest.removePrefix("Shift+") }
                else break
            }
            return KeyChord(rest, shift, ctrl)
        }

        /**
         * The chord a key press is, from the browser's key name and modifiers; null for a modifier alone or a press with Alt
         * (the finger key's). A letter is named in capitals whatever Shift and Caps Lock do; a symbol key is named by the
         * character it types, which already says Shift ("?" is "?", never "Shift+/").
         */
        fun of(key: DesktopKey): KeyChord? {
            if (key.key in MODIFIERS || key.key.isEmpty() || key.alt) return null
            val name = when {
                key.key == " " || key.key == "Spacebar" -> "Space"
                key.key == "Esc" -> "Escape"
                key.key.length == 1 && key.key[0].isLetter() -> key.key.uppercase()
                else -> key.key
            }
            val printed = name.length == 1 && !name[0].isLetter() && name[0] != ' '
            return KeyChord(name, shift = key.shift && !printed, ctrl = key.ctrl || key.meta)
        }

        /** WEB-031, WEB-035: the key a press is as a hold key ([HotkeyAction.hold]): Ctrl or ⌘ alone ("Control", "Meta"), or
         * a key without modifiers; null for anything else (Alt and Shift are the finger key). */
        fun holdOf(key: DesktopKey): KeyChord? = when {
            key.key == "Control" || key.key == "Meta" -> KeyChord(key.key)
            else -> of(key)?.takeIf { !it.ctrl && !it.shift }
        }
    }
}

/**
 * The places hotkeys act in, as the "?" sheet and Settings group them.
 */
sealed class HotkeyPlace(val title: String) {
    data object Table : HotkeyPlace("Table")
    data object Timeline : HotkeyPlace("Timeline mode")
    data object Pod : HotkeyPlace("Pod screens")
    data object Draft : HotkeyPlace("Draft pick, the card under the pointer")
    data object Editor : HotkeyPlace("Deck and cube editor")
    /** WEB-046: a card under the pointer in Build, Prepare and the editor; its keys are fixed ([FixedKey.cards]), so it has no
     * rows in Settings and is not in [all]. */
    data object Cards : HotkeyPlace("Build, Prepare and the editor, the card under the pointer")

    companion object {
        val all: List<HotkeyPlace> get() = listOf(Table, Timeline, Pod, Draft, Editor)
    }
}

/**
 * WEB-031: a rebindable hotkey: its [id] on the wire, what it does ([label]), where ([place]) and its default key ([default]).
 * Esc, Enter, 1–9, "?" and Alt are fixed ([FixedKey]).
 */
sealed class HotkeyAction(val id: String, val label: String, val place: HotkeyPlace, val default: KeyChord) {
    /** A key that acts while held and stops on release ([KeyChord.holdOf]), rather than on a press. */
    open val hold: Boolean get() = false
    data object Main : HotkeyAction("main", "Main button", HotkeyPlace.Table, KeyChord("Space"))
    data object MainHold : HotkeyAction("main-hold", "Main button's hold (End turn; on Resolve the whole Stack)", HotkeyPlace.Table,
        KeyChord("Space", shift = true))
    data object Undo : HotkeyAction("undo", "Undo", HotkeyPlace.Table, KeyChord("Z", ctrl = true))
    data object Fit : HotkeyAction("fit", "Zoom to fit", HotkeyPlace.Table, KeyChord("F"))
    data object Stack : HotkeyAction("stack", "Stack list", HotkeyPlace.Table, KeyChord("S"))
    data object Graveyard : HotkeyAction("graveyard", "Your graveyard", HotkeyPlace.Table, KeyChord("G"))
    data object Exile : HotkeyAction("exile", "Your exile", HotkeyPlace.Table, KeyChord("X"))
    data object OpponentGraveyard : HotkeyAction("opponent-graveyard", "The other player's graveyard", HotkeyPlace.Table,
        KeyChord("G", shift = true))
    data object OpponentExile : HotkeyAction("opponent-exile", "The other player's exile", HotkeyPlace.Table, KeyChord("X", shift = true))
    data object Mode : HotkeyAction("mode", "Next response mode (Control, Normal, Quick)", HotkeyPlace.Table, KeyChord("M"))
    /** WEB-031 (owner playtest 2026-11-15): held, the response mode is Control; released, back to the mode you had. */
    data object ControlHold : HotkeyAction("control-hold", "Control mode while held (back to your mode on release)", HotkeyPlace.Table,
        KeyChord("Control")) {
        override val hold: Boolean get() = true
    }
    data object Chat : HotkeyAction("chat", "Write in chat", HotkeyPlace.Table, KeyChord("C"))
    data object Timeline : HotkeyAction("timeline", "Timeline mode on / off", HotkeyPlace.Timeline, KeyChord("T"))
    data object Previous : HotkeyAction("previous", "Previous event", HotkeyPlace.Timeline, KeyChord("ArrowLeft"))
    data object Next : HotkeyAction("next", "Next event", HotkeyPlace.Timeline, KeyChord("ArrowRight"))
    data object Auto : HotkeyAction("auto", "Auto on / off", HotkeyPlace.Timeline, KeyChord("P"))
    data object NextTab : HotkeyAction("next-tab", "Next tab (Draft, Build, Stats, Games)", HotkeyPlace.Pod, KeyChord("Tab"))
    data object PreviousTab : HotkeyAction("previous-tab", "Previous tab", HotkeyPlace.Pod, KeyChord("Tab", shift = true))
    data object Keep : HotkeyAction("keep", "Keep", HotkeyPlace.Draft, KeyChord("K"))
    data object Burn : HotkeyAction("burn", "Burn", HotkeyPlace.Draft, KeyChord("B"))
    data object Unmark : HotkeyAction("unmark", "Unmark", HotkeyPlace.Draft, KeyChord("U"))
    /** WEB-041: saves the deck or cube being edited, as its Save button does. */
    data object Save : HotkeyAction("save", "Save", HotkeyPlace.Editor, KeyChord("S", ctrl = true))

    companion object {
        /** Every rebindable hotkey, in the order the "?" sheet and Settings list them. */
        val all: List<HotkeyAction> get() = listOf(Main, MainHold, Undo, Fit, Stack, Graveyard, Exile, OpponentGraveyard,
            OpponentExile, Mode, ControlHold, Chat, Timeline, Previous, Next, Auto, NextTab, PreviousTab, Keep, Burn, Unmark, Save)
        fun of(id: String): HotkeyAction? = all.firstOrNull { it.id == id }
    }
}

/** WEB-091: the keys that can't be rebound, as the "?" sheet lists them: [keys] as shown, what they do, where. */
data class FixedKey(val keys: String, val label: String, val place: HotkeyPlace) {
    companion object {
        val all: List<FixedKey> = listOf(
            FixedKey("Esc", "Close the top popup, Inspect, panel or dialog; drop an unsent cast", HotkeyPlace.Table),
            FixedKey("Enter", "The open panel's go-on on the main button (Cast, Done, OK, Pay), a dialog's main button, a draft pick's Confirm",
                HotkeyPlace.Table),
            FixedKey("1–9", "Choose the Nth mode, way or option of the open panel", HotkeyPlace.Table),
            FixedKey("Alt (held)", "Over a card: Inspect while held, the wheel scrolls it; elsewhere pauses (Shift works too)", HotkeyPlace.Table),
            FixedKey("?", "This list of keys", HotkeyPlace.Table))

        /** WEB-046: the keys on a card under the pointer in Build, Prepare and the editor (its edge zones, WEB-045). Fixed: ← and →
         * are the timeline's keys too, and one key does one thing in the settings (WEB-035). */
        val cards: List<FixedKey> = listOf(
            FixedKey("←", "Move one copy to its left edge zone's section", HotkeyPlace.Cards),
            FixedKey("→", "Move one copy to its right edge zone's section", HotkeyPlace.Cards),
            // WEB-045 (owner playtest 2026-11-16): moving every copy, the only thing Build's and Prepare's menus did besides
            FixedKey("Shift+click", "On an edge zone: move every copy there", HotkeyPlace.Cards),
            FixedKey("↓", "Open its menu (the editor's cards)", HotkeyPlace.Cards),
            FixedKey("Alt (held)", "Show it large while held", HotkeyPlace.Cards))
    }
}

/**
 * WEB-033 (decision 23): the player's hotkeys: each [HotkeyAction]'s key, its default unless [overrides] says otherwise (a
 * chord's [KeyChord.text], or "" for no key). One key per action and one action per key: binding a key another action has
 * leaves that action without one ([bind]). Kept on the account as [overrides] (AccountSettings.keyBindings).
 */
data class KeyBindings(val overrides: Map<String, String> = emptyMap()) {
    /** The key of [action], null when it has none. */
    fun keyOf(action: HotkeyAction): KeyChord? {
        val set = overrides[action.id] ?: return action.default.takeIf { default -> HotkeyAction.all.none { other ->
            other != action && overrides[other.id]?.let(KeyChord::parse) == default } }
        return KeyChord.parse(set)
    }

    /** The action [chord] does, null when none. */
    fun actionOf(chord: KeyChord): HotkeyAction? = HotkeyAction.all.firstOrNull { keyOf(it) == chord }

    /** The result of binding a key: the new bindings, and the action that lost the key to it ([took]), if any. */
    data class Bound(val bindings: KeyBindings, val took: HotkeyAction?)

    /**
     * [action] gets [chord] (null: no key). An action that had [chord] is left without a key; the bindings keep only what
     * differs from the defaults.
     */
    fun bind(action: HotkeyAction, chord: KeyChord?): Bound {
        val took = chord?.let(::actionOf)?.takeIf { it != action }
        val keys = HotkeyAction.all.associateWith { keyOf(it) }.toMutableMap()
        keys[action] = chord
        if (took != null) keys[took] = null
        return Bound(of(keys), took)
    }

    /** "Reset all": every hotkey on its default. */
    fun reset(): KeyBindings = KeyBindings()

    companion object {
        /** A key that can't be bound (WEB-092: Esc, Enter, 1–9, "?" and the finger key are fixed); null when [chord] can. */
        fun refusal(chord: KeyChord): String? = when {
            chord.key == "Escape" || chord.key == "Enter" -> "${chord.label} can't be changed."
            !chord.ctrl && chord.key.length == 1 && chord.key[0] in '1'..'9' -> "1–9 choose options in panels."
            chord.key == "?" -> "? opens the list of keys."
            else -> null
        }

        /** The bindings giving each action its key in [keys], kept as what differs from the defaults. */
        fun of(keys: Map<HotkeyAction, KeyChord?>): KeyBindings = KeyBindings(HotkeyAction.all.mapNotNull { action ->
            val key = keys[action]
            if (key == action.default) null else action.id to (key?.text ?: "")
        }.toMap())
    }
}

/**
 * The account's hotkeys on this device while signed in on a desktop layout (WEB-033): read from the account settings the
 * device holds, then the server's; Settings changes them ([set]). Main thread.
 */
@Stable
class KeyBindingsState {
    var bindings by mutableStateOf(KeyBindings()); private set
    fun set(next: KeyBindings) {
        if (next == bindings) return
        bindings = next
        AppLog.info("keys", "Hotkeys: ${if (next.overrides.isEmpty()) "the defaults" else next.overrides.entries.joinToString { "${it.key}=${it.value.ifEmpty { "none" }}" }}")
    }
}

/** The account's hotkeys; the defaults where nothing provides them (tests, the phone layout). */
val LocalKeyBindings = staticCompositionLocalOf<KeyBindingsState?> { null }

/** The hotkeys in effect here. */
@Composable
fun currentKeyBindings(): KeyBindings = LocalKeyBindings.current?.bindings ?: KeyBindings()

/**
 * WEB-031: what a hotkey presses on a control: its tap and its hold, as a click and a right-click do ([ActionSquare] fills
 * them while the control is composed). The main button and Undo have one each on the desktop table.
 */
@Stable
class ControlKeys {
    private var owner: Any? = null
    var tap: (() -> Unit)? = null; private set
    var hold: (() -> Unit)? = null; private set
    fun set(key: Any, tap: () -> Unit, hold: () -> Unit) { owner = key; this.tap = tap; this.hold = hold }
    fun clear(key: Any) { if (owner === key) { owner = null; tap = null; hold = null } }
}

/** Fills [keys] with a control's [tap] and [hold] while composed (nothing when [keys] is null). */
@Composable
fun ControlKeysTarget(keys: ControlKeys?, tap: () -> Unit, hold: () -> Unit) {
    if (keys == null) return
    val key = remember { Any() }
    SideEffect { keys.set(key, tap, hold) }
    DisposableEffect(keys, key) { onDispose { keys.clear(key) } }
}

/**
 * WEB-032 (1–9 choose the Nth mode, way or option): the options of the open panel's choices, the newest shown first
 * ([choose]). Each choice section registers its options while composed ([NumberedOptions]).
 */
@Stable
class PanelOptions {
    private val entries = mutableListOf<Pair<Any, List<() -> Unit>>>()
    fun put(key: Any, options: List<() -> Unit>) {
        val at = entries.indexOfFirst { it.first === key }
        if (at >= 0) entries[at] = key to options else entries += key to options
    }
    fun remove(key: Any) { entries.removeAll { it.first === key } }
    /** Chooses the [n]th option (from 1) of the choice shown last; false when there is none. */
    fun choose(n: Int): Boolean {
        val options = entries.lastOrNull { it.second.isNotEmpty() }?.second ?: return false
        val option = options.getOrNull(n - 1) ?: return false
        option()
        return true
    }
}

/** The open panels' options on the desktop table; null elsewhere. */
val LocalPanelOptions = staticCompositionLocalOf<PanelOptions?> { null }

/** Registers [options] (in the order shown) for the 1–9 keys while composed (WEB-032). */
@Composable
fun NumberedOptions(options: List<() -> Unit>) {
    val panel = LocalPanelOptions.current ?: return
    val key = remember { Any() }
    SideEffect { panel.put(key, options) }
    DisposableEffect(panel, key) { onDispose { panel.remove(key) } }
}

/**
 * WEB-024, WEB-086: a card outside the table's scene the finger key inspects when the pointer is over it (the play shown, a
 * panel's or a list's card): its id, which the table's Inspect opens, or [open] when the card has an Inspect of its own (a
 * panel's card: its panel's Inspect, drawn over the panel). Set by the mouse entering and leaving it. Main thread.
 */
@Stable
class FingerTargets {
    var hovered: String? = null; private set
    /** The hovered card's own Inspect, opened (true) while the finger key is held over it and closed (false) as it is let
     * go; null: the table's Inspect of [hovered]. */
    var open: ((Boolean) -> Unit)? = null; private set
    fun enter(id: String, open: ((Boolean) -> Unit)? = null) { hovered = id; this.open = open }
    fun leave(id: String) { if (hovered == id) { hovered = null; open = null } }
}

/** The desktop table's [FingerTargets]; null in the phone layout. */
val LocalFingerTargets = staticCompositionLocalOf<FingerTargets?> { null }

/**
 * WEB-024, WEB-086 (prod report YFJWGG, owner 2026-11-29: "Alt hover does not work in discard window. Should work in all
 * windows"): the finger key (Alt, or Shift) held with the pointer over this card inspects it until let go, as holding a finger
 * on it does on the phone: on the desktop table the table's Inspect of [id] (a card or Stack entry), or the card's own
 * Inspect [open] when it has one (a panel's card); elsewhere in the desktop layout (a pod's screens) [open], heard by this
 * card while the pointer is on it. Nothing in the phone layout.
 */
@Composable
fun androidx.compose.ui.Modifier.fingerTarget(id: String, open: ((Boolean) -> Unit)? = null): androidx.compose.ui.Modifier {
    val current by rememberUpdatedState(open)
    val opener = remember { { on: Boolean -> current?.invoke(on); Unit } }
    val targets = LocalFingerTargets.current
    if (targets == null) return if (open != null && desktopLayout()) fingerInspectAlone(id, opener) else this
    DisposableEffect(targets, id) { onDispose { targets.leave(id) } }
    return mouseHover(id) { over -> if (over) targets.enter(id, opener.takeIf { current != null }) else targets.leave(id) }
}

/** [fingerTarget] off the desktop table: the card hears the finger keys itself while the pointer is on it, and their
 * release while its Inspect is open. */
@Composable
private fun androidx.compose.ui.Modifier.fingerInspectAlone(id: String, open: (Boolean) -> Unit): androidx.compose.ui.Modifier {
    var over by remember { mutableStateOf(false) }
    val finger = remember { DesktopFingerKey() }
    DesktopKeyboard.Listen(over || finger.held) { key ->
        fun apply(effects: List<DesktopFingerKey.Effect>, how: String) {
            if (effects.all { it is DesktopFingerKey.Effect.Pause }) return
            AppLog.info("keys", "Finger key ${key.key} $how over ${id.take(40)}: ${effects.joinToString()}")
            for (effect in effects) when (effect) {
                is DesktopFingerKey.Effect.Inspect -> open(true)
                DesktopFingerKey.Effect.Close -> open(false)
                is DesktopFingerKey.Effect.Pause -> Unit
            }
        }
        if (key.key != "Alt" && key.key != "Shift") {
            // WEB-086: Shift pressed with another key is that key's hotkey: what it opened closes at once
            if (key.down && !key.repeat) apply(finger.chord(), "lifted by ${key.key} (a chord)")
            return@Listen false
        }
        if (key.repeat) return@Listen finger.held
        if (key.down && key.textField) return@Listen false
        val effects = if (key.down) finger.press(key.key, id.takeIf { over }) else finger.release(key.key)
        apply(effects, if (key.down) "down" else key.lost?.let { "let go ($it)" } ?: "up")
        effects.isNotEmpty() || finger.held
    }
    // A card that goes while its Inspect is open closes it
    DisposableEffect(Unit) { onDispose { if (finger.held) open(false) } }
    return mouseHover(id) { over = it }
}

/** WEB-031: the hotkey a page key is, in [bindings]: the chord ([KeyChord.of]) and its action, when the key goes down and no
 * text field has the keyboard (WEB-090: hotkeys never act then). */
fun hotkeyOf(key: DesktopKey, bindings: KeyBindings): HotkeyAction? {
    if (!key.down || key.textField) return null
    return KeyChord.of(key)?.let(bindings::actionOf)
}

/** WEB-031, WEB-032: what the desktop table's hotkeys press: the main button, Undo, and the open panel's numbered options. */
@Stable
class TableHotkeys {
    val main = ControlKeys()
    val undo = ControlKeys()
    val options = PanelOptions()
}

/** WEB-031: how long the hold key is held alone before Control mode begins: a quicker second key makes a chord (Ctrl+Z). */
const val CONTROL_HOLD_DELAY_MILLIS = 250L

/**
 * WEB-031 (owner playtest 2026-11-15: "hold control to stay in control mode until you release it, returning to your current
 * mode"): the hold key ([HotkeyAction.ControlHold]) on the desktop table. Held alone for [delayMillis] it [begin]s the hold
 * (the response mode turns Control; what it was is kept, null when nothing changed); let go, or another key pressed with it
 * (a chord: Ctrl+Z is Undo, as Shift with a key is that key's hotkey, WEB-024), it [end]s, back to what it was. Main thread.
 */
@Stable
class HoldKey<T : Any>(private val scope: kotlinx.coroutines.CoroutineScope, private val begin: (String) -> T?,
    private val end: (T, String) -> Unit, private val delayMillis: Long = CONTROL_HOLD_DELAY_MILLIS) {
    private var key: String? = null
    private var job: kotlinx.coroutines.Job? = null
    private var kept: T? = null
    /** Whether the hold key is down. */
    val held: Boolean get() = key != null
    /** Whether the hold began (the key held alone long enough). */
    var holding: Boolean = false; private set

    /** The hold key [name] went down. */
    fun press(name: String) {
        if (key != null) return
        key = name
        job = scope.launch {
            kotlinx.coroutines.delay(delayMillis)
            holding = true
            kept = begin(name)
        }
    }

    /** The hold key is let go, or a chord made of it ([why]): the hold ends. */
    fun release(why: String) {
        val name = key ?: return
        key = null
        job?.cancel(); job = null
        val was = kept
        kept = null
        if (holding && was != null) end(was, why)
        else if (!holding) AppLog.info("keys", "Hold key $name: $why before Control mode began")
        holding = false
    }
}

/** The desktop table's [TableHotkeys]; null in the phone layout. */
val LocalTableHotkeys = staticCompositionLocalOf<TableHotkeys?> { null }
