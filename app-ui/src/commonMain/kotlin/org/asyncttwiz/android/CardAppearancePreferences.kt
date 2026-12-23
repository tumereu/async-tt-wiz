package org.asyncttwiz.android

import androidx.compose.runtime.*
import org.asyncttwiz.appui.AppPlatform

enum class CardArea(val label: String) { HAND("Hand"), PILES("Piles"), STACK("Stack"), PANELS("Panels") }
/** TBL-035: the per-text sizes (notes are gone with the tabletop controls, I-D52). */
enum class CardTextScalePart(val label: String) { TITLE("Title"), VALUES("P/T & counters") }

/** Presentation only. Defaults deliberately preserve the existing table's dimensions. [layout]: how much larger the layout
 * draws each area's cards at the same slider sizes (WEB-022; the phone's 1×). */
data class CardAppearance(
    val cardSize: Float = 1f,
    val customizeAreas: Boolean = false,
    val areas: Map<CardArea, Float> = emptyMap(),
    val textSize: Float = 1f,
    val customizeText: Boolean = false,
    val text: Map<CardTextScalePart, Float> = emptyMap(),
    val layout: LayoutCardScale = LayoutCardScale(),
    /** TBL-139 (owner 2026-11-16): hand cards drawn as their whole printed picture rather than the app's card frame. */
    val handFullPicture: Boolean = false,
    /** TBL-139 (owner 2026-11-16): battlefield cards drawn as their whole printed picture rather than the app's card frame. */
    val battlefieldFullPicture: Boolean = false,
    /** TBL-247 (owner 2026-11-29): the mana cost symbols on hand, panel and picker cards (TBL-246)
     * show. */
    val manaCosts: Boolean = false,
    /** CMB-104 (owner, 2026-12-23): how every creature shows its keyword badges outside combat: Off, or in a style (CMB-105). */
    val badgesOutsideCombat: OutsideCombatBadges = OutsideCombatBadges.DEFAULT,
    /** CMB-064, CMB-104 (owner, 2026-12-23): the keyword badges' style in combat, on every creature and the attackers' copies. */
    val badgesInCombat: BadgeStyle = BadgeStyle.IN_COMBAT_DEFAULT,
) {
    /** The slider size of [area] (TBL-034), as Settings shows it. */
    fun slider(area: CardArea) = cardScale(if (customizeAreas) areas[area] ?: cardSize else cardSize)
    /** How large [area]'s cards are drawn: its slider size on top of the layout's own ([layout]). */
    fun size(area: CardArea) = slider(area) * layout.of(area)
    /** How large battlefield cards are drawn (before zoom): the card size on top of the layout's own ([layout]). */
    val battlefield: Float get() = cardScale(cardSize) * layout.battlefield
    fun text(part: CardTextScalePart) = cardScale(if (customizeText) text[part] ?: textSize else textSize)
}

/** WEB-022: how much larger than the phone's a layout draws the cards of the battlefield and each area at the same slider
 * sizes (TBL-034's sliders scale on top of it). */
data class LayoutCardScale(val battlefield: Float = 1f, val areas: Map<CardArea, Float> = emptyMap()) {
    fun of(area: CardArea) = areas[area] ?: 1f
}

const val MIN_CARD_SCALE = .5f
const val MAX_CARD_SCALE = 3f
fun cardScale(value: Float) = if (value.isFinite()) value.coerceIn(MIN_CARD_SCALE, MAX_CARD_SCALE) else 1f
fun parseCardScale(value: String): Float? = value.trim().toFloatOrNull()
    ?.takeIf { it.isFinite() }?.let(::cardScale)

/** WEB-022 (owner, desktop playtest 2026-11-14: "Battlefield cards can be at least twice as big, hand cards can be maybe 30%
 * bigger"): the desktop layout draws hand cards 2.6× the phone's (2× before), the piles 1.6× (twice the 32 dp a landscape
 * bar row fits, filling the taller seat header, [DesktopTable.PILE_HEIGHT]) and the Stack's and panels' cards 2× (1.5×
 * before), with every slider at 1×. Battlefield cards 4× (owner 2026-11-24; 2× before): where the six battlefield rows don't
 * fit the window even at the phone's least zoom, the desktop table zooms out further ([DesktopTable.MIN_ZOOM]), so the
 * opening view (TBL-121) and Fit table still show them all. WEB-015 (owner playtest 2026-11-15, an Arena-style fan partly
 * below the window's bottom): hand cards 5.2×, the part of them in view at rest as tall as the action area. */
val DesktopCardScale = LayoutCardScale(battlefield = 4f,
    areas = mapOf(CardArea.HAND to 5.2f, CardArea.PILES to 1.6f, CardArea.STACK to 2f, CardArea.PANELS to 2f))

/** The phone layout's card settings before the player changes them (TBL-034, TBL-035, TBL-247; owner, 2026-12-04): "Customize
 * per area" on with Hand at 1.25× (the others at 1×), "Customize per text" on with Title at 0.75× (P/T & counters at 1×), and
 * the mana costs shown. */
val PhoneCardAppearance = CardAppearance(customizeAreas = true, areas = mapOf(CardArea.HAND to 1.25f), customizeText = true,
    text = mapOf(CardTextScalePart.TITLE to .75f), manaCosts = true)

/** The desktop layout's card sizes before the player changes them (WEB-022, WEB-084): every size slider at 1×, on top of
 * [DesktopCardScale]; TBL-139 (owner 2026-11-16): its hand cards as full pictures, its battlefield's not; (owner, 2026-12-04)
 * as the phone's, Title at 0.75× and the mana costs shown, its hand not enlarged (it is sized for its fan, WEB-015). */
val DesktopCardAppearance = CardAppearance(layout = DesktopCardScale, handFullPicture = true, customizeText = true,
    text = mapOf(CardTextScalePart.TITLE to .75f), manaCosts = true)

/** One file for the device, intentionally independent of account IDs and logout cleanup. WEB-019: one per layout, the
 * desktop layout's ([AppLayout.Desktop]) starting from [DesktopCardAppearance]. */
class CardAppearancePreferences(platform: AppPlatform, layout: AppLayout = AppLayout.Phone) {
    private val defaults = if (layout == AppLayout.Desktop) DesktopCardAppearance else PhoneCardAppearance
    private val layoutName = if (layout == AppLayout.Desktop) "desktop layout" else "phone layout"
    // WEB-022: since 2026-11-14 the desktop layout's sliders scale on top of its own sizes (DesktopCardScale), so its store
    // starts afresh rather than multiplying the sizes saved before
    private val store = platform.preferences(if (layout == AppLayout.Desktop) "card-sizes-desktop" else "card-appearance")
    /**
     * The stored settings, each missing one at its default. Owner, 2026-12-04: the customize switches start on (with the
     * defaults' per-area and per-text sizes) only while the player hasn't moved the Card size or Card text size slider; one who
     * did keeps every area at their size, every text at their text size, as before.
     */
    fun read(): CardAppearance {
        val size = store.getFloat("size", defaults.cardSize)
        val text = store.getFloat("text", defaults.textSize)
        val sized = store.contains("size")
        val texted = store.contains("text")
        if (loggedDefaults.add(layoutName) && !sized && !texted)
            AppLog.info("settings", "Card appearance defaults in use ($layoutName): ${CardArea.entries.joinToString { "${it.label.lowercase()} " +
                "${defaults.slider(it)}×" }}, ${CardTextScalePart.entries.joinToString { "${it.label.lowercase()} ${defaults.text(it)}×" }}, " +
                "mana costs ${if (store.getBoolean(MANA_COSTS, defaults.manaCosts)) "on" else "off"}, keyword badges outside combat " +
                "${OutsideCombatBadges.byId(store.getString(BADGES_OUTSIDE_COMBAT, defaults.badgesOutsideCombat.id)).label}, in combat " +
                BadgeStyle.byId(store.getString(BADGES_IN_COMBAT, defaults.badgesInCombat.id)).label)
        return CardAppearance(cardScale(size), store.getBoolean("custom-areas", defaults.customizeAreas && !sized),
            CardArea.entries.associateWith { cardScale(store.getFloat("area/${it.name}", if (sized) size else defaults.areas[it] ?: size)) },
            cardScale(text), store.getBoolean("custom-text", defaults.customizeText && !texted),
            CardTextScalePart.entries.associateWith { cardScale(store.getFloat("text/${it.name}", if (texted) text else defaults.text[it] ?: text)) },
            defaults.layout,
            store.getBoolean(HAND_FULL_PICTURE, defaults.handFullPicture),
            store.getBoolean(BATTLEFIELD_FULL_PICTURE, defaults.battlefieldFullPicture),
            store.getBoolean(MANA_COSTS, defaults.manaCosts),
            OutsideCombatBadges.byId(store.getString(BADGES_OUTSIDE_COMBAT, defaults.badgesOutsideCombat.id)),
            BadgeStyle.byId(store.getString(BADGES_IN_COMBAT, defaults.badgesInCombat.id)))
    }

    /** CMB-104: how every creature shows its keyword badges outside combat ([badges]: Off or a style). */
    fun badgesOutsideCombat(badges: OutsideCombatBadges) {
        AppLog.info("settings", "Keyword badges outside combat: ${badges.label} ($layoutName)")
        store.edit().putString(BADGES_OUTSIDE_COMBAT, badges.id).apply()
    }

    /** CMB-064, CMB-104: the keyword badges' [style] in combat. */
    fun badgesInCombat(style: BadgeStyle) {
        AppLog.info("settings", "Keyword badges in combat: ${style.label} ($layoutName)")
        store.edit().putString(BADGES_IN_COMBAT, style.id).apply()
    }

    /** TBL-247: the mana cost symbols (TBL-246) show, or not ([enabled]). */
    fun manaCosts(enabled: Boolean) {
        AppLog.info("settings", "Show mana costs ${if (enabled) "on" else "off"} ($layoutName)")
        store.edit().putBoolean(MANA_COSTS, enabled).apply()
    }

    /** TBL-139: hand cards ([hand]) or battlefield cards drawn as their whole printed picture, or not ([enabled]). */
    fun fullPicture(hand: Boolean, enabled: Boolean) {
        AppLog.info("settings", "${if (hand) "Hand" else "Battlefield"} cards: full picture ${if (enabled) "on" else "off"} ($layoutName)")
        store.edit().putBoolean(if (hand) HAND_FULL_PICTURE else BATTLEFIELD_FULL_PICTURE, enabled).apply()
    }

    /** Owner, 2026-12-04: moving the Card size slider before ever using "Customize per area" keeps the switch and the per-area
     * sizes the player was looking at (the defaults'), written with it. */
    fun setSize(value: Float, area: CardArea? = null) {
        val edit = store.edit()
        if (area == null && !store.contains("custom-areas")) {
            val now = read()
            edit.putBoolean("custom-areas", now.customizeAreas)
            if (now.customizeAreas) for (each in CardArea.entries) edit.putFloat("area/${each.name}", now.areas[each] ?: now.cardSize)
        }
        edit.putFloat(area?.let { "area/${it.name}" } ?: "size", cardScale(value)).apply()
    }
    /** As [setSize], for the Card text size slider and "Customize per text". */
    fun setText(value: Float, part: CardTextScalePart? = null) {
        val edit = store.edit()
        if (part == null && !store.contains("custom-text")) {
            val now = read()
            edit.putBoolean("custom-text", now.customizeText)
            if (now.customizeText) for (each in CardTextScalePart.entries) edit.putFloat("text/${each.name}", now.text[each] ?: now.textSize)
        }
        edit.putFloat(part?.let { "text/${it.name}" } ?: "text", cardScale(value)).apply()
    }
    fun customizeAreas(enabled: Boolean) {
        val edit = store.edit().putBoolean("custom-areas", enabled)
        if (enabled && !read().customizeAreas) for (area in CardArea.entries) edit.putFloat("area/${area.name}", read().cardSize)
        edit.apply()
    }
    fun customizeText(enabled: Boolean) {
        val edit = store.edit().putBoolean("custom-text", enabled)
        if (enabled && !read().customizeText) for (part in CardTextScalePart.entries) edit.putFloat("text/${part.name}", read().textSize)
        edit.apply()
    }
    fun observe(change: () -> Unit): () -> Unit = store.observe { change() }

    private companion object {
        /** The layouts whose defaults were logged ([read]): once each. */
        val loggedDefaults = mutableSetOf<String>()
        const val HAND_FULL_PICTURE = "full-picture/hand"
        const val BATTLEFIELD_FULL_PICTURE = "full-picture/battlefield"
        const val MANA_COSTS = "mana-costs"
        const val BADGES_OUTSIDE_COMBAT = "keyword-badges/outside-combat"
        const val BADGES_IN_COMBAT = "keyword-badges/in-combat"
    }
}

@Composable
fun rememberCardAppearancePreferences(): CardAppearancePreferences {
    val platform = AppPlatform.current
    // WEB-019: the sizes of the layout the app is drawn in
    val layout = LocalAppLayout.current
    return remember(platform, layout) { CardAppearancePreferences(platform, layout) }
}

@Composable
fun CardAppearancePreferences.state(): State<CardAppearance> {
    val state = remember(this) { mutableStateOf(read()) }
    DisposableEffect(this) {
        val stop = observe { state.value = read() }
        state.value = read()
        onDispose { stop() }
    }
    return state
}

@Composable
fun rememberCardAppearance(): CardAppearance = rememberCardAppearancePreferences().state().value
