package org.asyncttwiz.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.automatum.CombatShown
import org.asyncttwiz.automatum.ComputedCard
import org.asyncttwiz.protocol.TurnPosition
import org.asyncttwiz.protocol.TurnState

/**
 * CMB-104 (owner, 2026-12-23): Settings → Table → Keyword badges, "Outside combat": how every creature shows its keyword badges
 * outside combat: not at all ([Off], the default) or in one of the badge styles ([BadgeStyle]).
 */
sealed interface OutsideCombatBadges {
    /** What the preferences store it as. */
    val id: String
    val label: String

    /** No keyword badges outside combat. */
    data object Off : OutsideCombatBadges {
        override val id get() = "off"
        override val label get() = "Off"
    }

    companion object {
        /** The choices, in Settings' order. */
        val all: List<OutsideCombatBadges> get() = listOf(Off, BadgeStyle.Icons, BadgeStyle.IconsAndWords)
        val DEFAULT: OutsideCombatBadges get() = Off
        fun byId(id: String?): OutsideCombatBadges = all.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * CMB-105 (owner, 2026-12-14): how keyword badges look. CMB-064, CMB-104 (owner, 2026-12-23): Settings → Table → Keyword
 * badges, "In combat", the style from the declaration of attackers until the combat ends ([IconsAndWords] by default); also
 * one of "Outside combat"'s choices.
 */
sealed interface BadgeStyle : OutsideCombatBadges {
    /** One small icon for each keyword (CMB-106). */
    data object Icons : BadgeStyle {
        override val id get() = "icons"
        override val label get() = "Icons"
    }

    /** The keyword's icon followed by the keyword written out ("flying"; named so, owner, 2026-12-17). */
    data object IconsAndWords : BadgeStyle {
        override val id get() = "words"
        override val label get() = "Icons and words"
    }

    companion object {
        /** "In combat"'s choices, in Settings' order. */
        val all: List<BadgeStyle> get() = listOf(Icons, IconsAndWords)
        /** "In combat"'s default. */
        val IN_COMBAT_DEFAULT: BadgeStyle get() = IconsAndWords
        fun byId(id: String?): BadgeStyle = all.firstOrNull { it.id == id } ?: IN_COMBAT_DEFAULT
    }
}

/** One keyword badge: the [keyword] as the engine names it ("First strike", "Ward"; CMB-107: or [KeywordBadges.MUST_ATTACK]'s,
 * [KeywordBadges.MUST_BLOCK]'s) and the [words] its badge shows and is read aloud with ("first strike", "ward {2}"). */
data class KeywordBadge(val keyword: String, val words: String)

/** CMB-064, CMB-103, CMB-104 (owner, 2026-12-14, 2026-12-23): which keyword badges a creature shows, and where. */
object KeywordBadges {
    /** CMB-103: the keywords with a badge, in the order they show. */
    val KEYWORDS = listOf("Flying", "Reach", "Menace", "Trample", "First strike", "Double strike", "Deathtouch", "Lifelink", "Vigilance",
        "Haste", "Hexproof", "Ward", "Indestructible", "Defender")

    /** CMB-107 (owner, 2026-12-24): on a creature that must attack or block and isn't declared to yet, after its keywords' badges, so those
     * stay where they are when it goes. */
    val MUST_ATTACK = KeywordBadge("Must attack", "must attack")
    val MUST_BLOCK = KeywordBadge("Must block", "must block")

    /**
     * CMB-107 (owner, 2026-12-24; CR 508.1d, 509.1c): the creatures that carry [MUST_ATTACK] or [MUST_BLOCK] while [shown]'s declaration is made:
     * those that must be in it and aren't among the [declared] attackers or blockers yet. None once it may be made as it stands: where only some
     * of them can attack, the others needn't.
     */
    fun must(shown: CombatShown, declared: Set<String>): Map<String, KeywordBadge> =
        if (shown.choices.declaring == null || shown.draftRefusal == null) emptyMap()
        else (shown.choices.must - declared).associateWith { if (shown.choices.attackers) MUST_ATTACK else MUST_BLOCK }

    /** The badges of [card] as Automatum works it out now (its keywords gained and lost included), in [KEYWORDS]' order, each
     * keyword once; a ward with a mana cost carries its cost ("ward {2}"), one badge for each different ward. */
    fun of(card: ComputedCard?): List<KeywordBadge> {
        val keywords = card?.keywords.orEmpty()
        return KEYWORDS.filter { k -> keywords.any { it.equals(k, ignoreCase = true) } }.flatMap { k ->
            // A ward's cost keeps its symbols as written ("ward {2}")
            if (k == "Ward") card?.wards.orEmpty().ifEmpty { listOf(k) }.map { KeywordBadge(k, "ward" + it.removePrefix("Ward")) }
            else listOf(KeywordBadge(k, k.lowercase()))
        }
    }

    /**
     * CMB-064, CMB-104 (owner, 2026-12-23): the style a creature's own battlefield card shows its badges in now, null for none:
     * in combat ([inCombat], from the declaration of attackers until the combat ends) every creature's on both battlefields,
     * tapped too, in [inCombatStyle]; outside it every creature's in [outsideCombat], none with Off. A closed group shows them
     * on its top card only ([groupTop]).
     */
    fun onBattlefield(outsideCombat: OutsideCombatBadges, inCombatStyle: BadgeStyle, inCombat: Boolean, creature: Boolean,
        groupTop: Boolean): BadgeStyle? = when {
        !creature || !groupTop -> null
        inCombat -> inCombatStyle
        else -> outsideCombat as? BadgeStyle
    }

    /** The steps from the declaration of attackers until the combat ends (CMB-064): the end of combat step included. */
    private val COMBAT_STEPS = setOf(TurnPosition.DECLARE_ATTACKERS, TurnPosition.DECLARE_BLOCKERS, TurnPosition.FIRST_STRIKE_DAMAGE,
        TurnPosition.COMBAT_DAMAGE, TurnPosition.END_COMBAT)

    /** CMB-064 (owner, 2026-12-23): whether [turn] is in combat for the keyword badges: from the declaration of attackers until
     * the combat ends, whoever attacks. */
    fun inCombat(turn: TurnState): Boolean = TurnPosition.of(turn) in COMBAT_STEPS
}

/**
 * CMB-065, CMB-105 (owner, 2026-12-15): how big keyword badges are drawn. Their size comes from the card's own size, its untapped
 * width, never from its drawn bounds: a tapped card, lying sideways and so drawn wider, shows badges of the same size as an
 * untapped card of the same size beside it. Full size from a card [FULL_CARD] dp wide; smaller with a smaller card.
 */
object KeywordBadgeSize {
    /** The card width (dp) from which keyword badges show at their full size. */
    const val FULL_CARD = 44f

    /** A badge's height (dp) on a full-size card: an icon badge's side, a word badge's height. */
    const val HEIGHT = 13f

    /** A word badge's text (sp) on a full-size card. */
    const val TEXT = 9f

    /** The smallest text (sp) a word badge's words shrink to before they are clipped. */
    const val MIN_TEXT = 3f

    /** The gap (dp) between icon badges side by side and between their rows, on a full-size card. */
    const val GAP = 1f

    /** A word badge's room (dp) besides its words on a full-size card: its icon, a gap and the padding after the words. */
    const val WORD_EXTRA = HEIGHT + 4f

    /** The card's own (untapped) width of a card drawn [width] × [height] dp: its shorter side, as a tapped card lies sideways. */
    fun cardWidth(width: Float, height: Float): Float = minOf(width, height)

    /** How much keyword badges scale on a card [cardWidth] dp wide (untapped): 1 at full size, smaller with the card. */
    fun scale(cardWidth: Float): Float = (cardWidth / FULL_CARD).coerceIn(.25f, 1f)

    /** The gap (dp) between icon badges on a card [cardWidth] dp wide. */
    fun gap(cardWidth: Float): Float = (GAP * scale(cardWidth)).coerceAtLeast(.5f)

    /**
     * The text size (sp) of [words] on a word badge of a card [cardWidth] dp wide (untapped): scaled with the card, and smaller
     * still where the words don't fit the card's width beside the badge's icon, never below [MIN_TEXT] (then clipped).
     */
    fun wordText(words: String, cardWidth: Float): Float {
        val z = scale(cardWidth)
        val room = (cardWidth - WORD_EXTRA * z).coerceAtLeast(1f)
        val natural = CombatStackPresentation.laneTextWidth(words, TEXT)
        return if (natural * z <= room) TEXT * z else maxOf(MIN_TEXT, TEXT * room / natural)
    }

    /** How many icon badges of a card [cardWidth] dp wide (untapped) sit side by side in [room] dp: as many as fit, at least one. */
    fun iconsPerRow(room: Float, cardWidth: Float): Int {
        val side = HEIGHT * scale(cardWidth)
        val gap = gap(cardWidth)
        return ((room + gap) / (side + gap)).toInt().coerceAtLeast(1)
    }

    /** [badges] in rows of icon badges, each as many as fit [room] dp (CMB-065). */
    fun <T> iconRows(badges: List<T>, room: Float, cardWidth: Float): List<List<T>> = badges.chunked(iconsPerRow(room, cardWidth))
}

/**
 * CMB-105, CMB-106 (owner, 2026-12-14): a creature's keyword badges as small icons, as many side by side as fit [room] dp (the
 * card as drawn), wrapping onto more rows; their size from the card's own width [cardWidth] (untapped), the same tapped or not
 * (CMB-065, owner, 2026-12-15). Drawn only, so a touch is the card's (TBL-240).
 */
@Composable
fun KeywordIconRow(badges: List<KeywordBadge>, room: Float, cardWidth: Float) {
    val gap = KeywordBadgeSize.gap(cardWidth)
    val side = KeywordBadgeSize.HEIGHT * KeywordBadgeSize.scale(cardWidth)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        for (row in KeywordBadgeSize.iconRows(badges, room, cardWidth))
            Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) { for (badge in row) KeywordIconBadge(badge, side) }
    }
}

/**
 * CMB-065, CMB-105 (owner, 2026-12-15): a creature's keyword [badges] in the viewer's style ([icons] or words), placed in the
 * column of its chips: icon badges in rows as many as fit [room] dp (the card as drawn); word badges one per line, the first
 * keyword nearest the card ([nearestFirst] when the column runs away from the card downward). Sized by [cardWidth], the card's
 * own (untapped) width.
 */
@Composable
fun KeywordBadgesView(badges: List<KeywordBadge>, icons: Boolean, room: Float, cardWidth: Float, nearestFirst: Boolean) {
    if (badges.isEmpty()) return
    if (icons) KeywordIconRow(badges, room, cardWidth)
    else for (badge in if (nearestFirst) badges else badges.asReversed()) KeywordWordBadge(badge, cardWidth)
}

/**
 * CMB-105 (owner, 2026-12-15): a keyword's word badge: its icon (CMB-106) and then its words ("ward {2}" with its cost as a
 * symbol, TBL-159) on one violet badge, no wider than the card's own width [cardWidth] (untapped), its size from that width the
 * same tapped or not (CMB-065); the words shrink further where they don't fit, then are clipped. Read aloud as its words; drawn
 * only, so a touch is the card's (TBL-240).
 */
@Composable
fun KeywordWordBadge(badge: KeywordBadge, cardWidth: Float) {
    val z = KeywordBadgeSize.scale(cardWidth)
    val height = KeywordBadgeSize.HEIGHT * z
    val size = KeywordBadgeSize.wordText(badge.words, cardWidth)
    val shape = RoundedCornerShape((6f * z).dp)
    Row(Modifier.widthIn(max = cardWidth.dp).height(height.dp).semantics { contentDescription = badge.words }
        .clip(shape).background(AutomatumViolet).padding(end = (3f * z).dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(height.dp)) {
            val inset = this.size.minDimension * .13f
            val inner = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
            translate(inset, inset) { keywordGlyph(badge.keyword, inner, Color.White, AutomatumViolet) }
        }
        Spacer(Modifier.width((1f * z).dp))
        val style = TextStyle(color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, lineHeight = (size + 2f).sp)
        // At the smallest text the words may still not fit: laid out whole and clipped by the badge's edge (a text squeezed below
        // its own width drew nothing at all)
        val text = Modifier.weight(1f, fill = false).wrapContentWidth(Alignment.Start, unbounded = true)
        if ('{' in badge.words) CardText(badge.words, text, style = style, maxLines = 1)
        else Text(badge.words, text, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

/** CMB-106: one keyword's icon badge, [size] dp square: a white glyph on the badges' violet, read aloud as its words. */
@Composable
fun KeywordIconBadge(badge: KeywordBadge, size: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size.dp).semantics { contentDescription = badge.words }) {
        drawRoundRect(AutomatumViolet, cornerRadius = CornerRadius(this.size.minDimension * .24f))
        val inset = this.size.minDimension * .13f
        val inner = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
        translate(inset, inset) { keywordGlyph(badge.keyword, inner, Color.White, AutomatumViolet) }
    }
}

/**
 * CMB-106 (owner, 2026-12-14): the app's own glyph of [keyword] in a [box] (px) at the origin, in [ink], its holes in [hole] (the
 * badge's colour): wings for flying, a bow with an arrow up for reach, two figures for menace, a boot over the ground for
 * trample, one sword for first strike, two for double strike, a skull for deathtouch, a heart with a plus for lifelink, an
 * eye for vigilance, a lightning bolt for haste, shields for hexproof (a hexagon on it), ward (a wave across it) and
 * indestructible (solid), a brick wall for defender. CMB-107 (owner, 2026-12-24): an exclamation mark in a broad arrow up for a
 * creature that must attack, in a solid shield for one that must block.
 */
fun DrawScope.keywordGlyph(keyword: String, box: Size, ink: Color, hole: Color) {
    val w = box.width
    val h = box.height
    fun p(x: Float, y: Float) = Offset(x * w, y * h)
    fun path(vararg points: Pair<Float, Float>) = Path().apply {
        points.forEachIndexed { n, (x, y) -> if (n == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h) }
        close()
    }
    val line = Stroke(w * .1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun shield() = Path().apply {
        moveTo(.5f * w, .04f * h)
        lineTo(.9f * w, .18f * h)
        lineTo(.86f * w, .52f * h)
        cubicTo(.82f * w, .76f * h, .66f * w, .88f * h, .5f * w, .97f * h)
        cubicTo(.34f * w, .88f * h, .18f * w, .76f * h, .14f * w, .52f * h)
        lineTo(.1f * w, .18f * h)
        close()
    }
    fun sword(cx: Float, half: Float, guard: Float) {
        drawPath(path(cx to .03f, cx + half to .2f, cx + half to .6f, cx - half to .6f, cx - half to .2f), ink)
        drawRect(ink, p(cx - guard, .6f), Size(guard * 2 * w, .1f * h))
        drawRect(ink, p(cx - half * .55f, .7f), Size(half * 1.1f * w, .18f * h))
        drawCircle(ink, half * .85f * w, p(cx, .92f))
    }
    /** An exclamation mark cut out of the glyph, its stroke from [top] to [bottom] and its dot at [dot]. */
    fun exclamation(top: Float, bottom: Float, dot: Float) {
        drawLine(hole, p(.5f, top), p(.5f, bottom), w * .15f, cap = StrokeCap.Round)
        drawCircle(hole, .085f * w, p(.5f, dot))
    }
    when (keyword) {
        "Flying" -> drawPath(Path().apply {
            // A wing: its leading edge up and to the right, three feathers along its trailing edge
            moveTo(.08f * w, .86f * h)
            cubicTo(.1f * w, .4f * h, .5f * w, .1f * h, .96f * w, .06f * h)
            lineTo(.78f * w, .34f * h)
            lineTo(.9f * w, .36f * h)
            lineTo(.64f * w, .6f * h)
            lineTo(.74f * w, .63f * h)
            lineTo(.42f * w, .84f * h)
            lineTo(.48f * w, .9f * h)
            close()
        }, ink)
        "Reach" -> {
            // A bow bent upward with its string, an arrow up through it
            drawPath(Path().apply { moveTo(.08f * w, .72f * h); quadraticTo(.5f * w, .12f * h, .92f * w, .72f * h) }, ink, style = line)
            drawLine(ink, p(.08f, .72f), p(.92f, .72f), w * .05f)
            drawLine(ink, p(.5f, .96f), p(.5f, .2f), w * .1f, cap = StrokeCap.Round)
            drawPath(path(.5f to .0f, .7f to .26f, .3f to .26f), ink)
        }
        "Menace" -> for (cx in listOf(.28f, .72f)) {
            // Two figures side by side
            drawCircle(ink, .15f * w, p(cx, .24f))
            drawRoundRect(ink, p(cx - .22f, .45f), Size(.44f * w, .55f * h), CornerRadius(.2f * w, .2f * w))
        }
        "Trample" -> {
            // A boot stamping on the ground
            drawPath(path(.22f to .04f, .56f to .04f, .56f to .44f, .92f to .56f, .92f to .74f, .22f to .74f), ink)
            drawLine(ink, p(.04f, .92f), p(.96f, .92f), h * .1f, cap = StrokeCap.Round)
        }
        "First strike" -> sword(.5f, .14f, .32f)
        "Double strike" -> { sword(.27f, .11f, .22f); sword(.73f, .11f, .22f) }
        "Deathtouch" -> {
            drawCircle(ink, .4f * w, p(.5f, .42f))
            drawRoundRect(ink, p(.28f, .58f), Size(.44f * w, .38f * h), CornerRadius(.08f * w))
            drawCircle(hole, .12f * w, p(.34f, .44f))
            drawCircle(hole, .12f * w, p(.66f, .44f))
            drawPath(path(.5f to .58f, .42f to .7f, .58f to .7f), hole)
            for (x in listOf(.42f, .58f)) drawLine(hole, p(x, .82f), p(x, .96f), w * .06f)
        }
        "Lifelink" -> {
            drawPath(Path().apply {
                moveTo(.5f * w, .94f * h)
                cubicTo(.06f * w, .64f * h, -.02f * w, .3f * h, .25f * w, .13f * h)
                cubicTo(.38f * w, .06f * h, .48f * w, .14f * h, .5f * w, .26f * h)
                cubicTo(.52f * w, .14f * h, .62f * w, .06f * h, .75f * w, .13f * h)
                cubicTo(1.02f * w, .3f * h, .94f * w, .64f * h, .5f * w, .94f * h)
                close()
            }, ink)
            drawLine(hole, p(.5f, .32f), p(.5f, .68f), w * .12f)
            drawLine(hole, p(.32f, .5f), p(.68f, .5f), w * .12f)
        }
        "Vigilance" -> {
            drawPath(Path().apply {
                moveTo(.02f * w, .5f * h)
                quadraticTo(.5f * w, .02f * h, .98f * w, .5f * h)
                quadraticTo(.5f * w, .98f * h, .02f * w, .5f * h)
                close()
            }, ink)
            drawCircle(hole, .2f * w, p(.5f, .5f))
            drawCircle(ink, .08f * w, p(.5f, .5f))
        }
        "Haste" -> drawPath(path(.62f to .0f, .16f to .56f, .46f to .56f, .34f to 1f, .84f to .4f, .54f to .4f, .7f to .0f), ink)
        "Hexproof" -> {
            drawPath(shield(), ink, style = Stroke(w * .1f, join = StrokeJoin.Round))
            drawPath(Path().apply {
                for (n in 0 until 6) {
                    val a = (n * 60.0 + 30.0) * kotlin.math.PI / 180.0
                    val x = .5f + .2f * kotlin.math.cos(a).toFloat()
                    val y = .48f + .2f * kotlin.math.sin(a).toFloat()
                    if (n == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h)
                }
                close()
            }, ink)
        }
        "Ward" -> {
            drawPath(shield(), ink, style = Stroke(w * .1f, join = StrokeJoin.Round))
            drawPath(Path().apply {
                moveTo(.24f * w, .5f * h)
                quadraticTo(.37f * w, .3f * h, .5f * w, .5f * h)
                quadraticTo(.63f * w, .7f * h, .76f * w, .5f * h)
            }, ink, style = Stroke(w * .1f, cap = StrokeCap.Round))
        }
        "Indestructible" -> drawPath(shield(), ink)
        "Defender" -> {
            // A brick wall: three courses, the middle one offset
            drawRect(ink, p(.04f, .16f), Size(.92f * w, .76f * h))
            val mortar = h * .06f
            for (y in listOf(.41f, .67f)) drawLine(hole, p(.04f, y), p(.96f, y), mortar)
            for ((x, y0, y1) in listOf(Triple(.5f, .16f, .41f), Triple(.28f, .41f, .67f), Triple(.72f, .41f, .67f), Triple(.5f, .67f, .92f)))
                drawLine(hole, p(x, y0), p(x, y1), mortar)
        }
        KeywordBadges.MUST_ATTACK.keyword -> {
            // A broad arrow up, towards the other player
            drawPath(path(.5f to 0f, .98f to .46f, .78f to .46f, .78f to 1f, .22f to 1f, .22f to .46f, .02f to .46f), ink)
            exclamation(.3f, .6f, .82f)
        }
        KeywordBadges.MUST_BLOCK.keyword -> { drawPath(shield(), ink); exclamation(.24f, .54f, .75f) }
        else -> drawCircle(ink, .3f * w, p(.5f, .5f))
    }
}
