package arcanum.engine.sets.vcube

import arcanum.api.Color
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Legality
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.casting.Snapshot
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** VCUBE chunk 10: a colour added to every card in every zone, every spell and every permanent (CR 105.3, 611.3, 613.1e). */
class VcubeChunk10EveryCardColoredScenariosTest {
    private val everything = "All cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors."
    private val tinter = Cards.invent("Straw Tinter", "{2}", "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\n$everything", "1/3")
    private val twin = Cards.invent("Vcube Reed Tinter", "{2}", "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\n$everything", "1/2")
    private val bear = Cards.invent("Vcube Untinted Bear", "{G}", "Creature — Bear", "", "2/2")
    private val golem = Cards.invent("Vcube Untinted Golem", "{1}", "Artifact Creature — Golem", "", "2/2")
    private val sage = Cards.invent("Vcube Untinted Sage", "{W}{B}", "Creature — Human Wizard", "", "1/1")
    private val hush = Cards.invent("Vcube Indigo Hush", "{3}{U}{U}", "Instant",
        "You may exile a blue card from your hand rather than pay this spell's mana cost.\nCounter target spell.")
    private val slay = Cards.invent("Vcube Slay the Pale", "{B}", "Instant", "Destroy target nonblack creature.")
    private val warded = Cards.invent("Vcube Tidebane Knight", "{W}", "Creature — Human Knight", "Protection from blue", "2/2")
    private val zap = Cards.invent("Vcube Tint Zap", "{R}", "Instant", "Vcube Tint Zap deals 1 damage to any target.")
    private val flush = Cards.invent("Vcube Ruddy Flush", "{R}", "Instant", "Target creature becomes the color of your choice until end of turn.")
    private val hymn = Cards.invent("Vcube Tidal Hymn", "{U}", "Sorcery", "You gain life equal to your devotion to blue.")
    private val census = Cards.invent("Vcube Hue Census", "{U}", "Sorcery", "You gain life equal to the number of colors among permanents you control.")
    private val fork = Cards.invent("Vcube Tint Echo", "{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val dull = Cards.invent("Vcube Dull Air", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature loses all abilities.")
    private val borrow = Cards.invent("Vcube Borrowed Hide", "{G}", "Instant", "Target creature you control becomes a copy of another target creature until end of turn.")
    private val slab = Cards.invent("Vcube Tint Millstone", "{1}", "Artifact",
        "{0}, {T}: Target player mills two cards. If two cards that share a color were milled this way, repeat this process.")
    private val herald = Cards.invent("Vcube Token Bellows", "{0}", "Sorcery", "Create a 1/1 colorless Thopter artifact creature token with flying.")
    private val eye = Cards.invent("Vcube Hueless Eye", "{4}", "Artifact", "You may cast colorless spells from the top of your library.")
    private val halves = Cards.inventFaces("Split", face("Vcube Grey", "{0}", "Sorcery", "You gain 1 life.", null, null, null), face("Vcube Dusk", "{0}", "Sorcery", "You gain 2 life.", null, null, null))

    /** Alice casts [card], a Tinter, choosing [color]; the first one is set up here, so a scenario's own setup comes before it. */
    private fun Scenario.tint(color: Color, card: String = tinter) {
        if (card == tinter) {
            alice.hand(card)
            alice.battlefield("Plains", "Plains")
        }
        alice.casts(card, paying = listOf("Plains", "Plains").takeIf { card == tinter })
        allPass()
        assertEquals(alice.id, decision<Decision.ChooseColor>().player)
        alice.answers(Answer.ColorChoice(color))
        assertNull(state.pending)
    }

    private fun Scenario.colors(id: ObjectId): List<Color>? = view()[id]?.characteristics?.colors
    private fun Scenario.colors(name: String): List<Color>? = colors(card(name))

    // CR 105.3, 109.2a, 400.11c: every zone, every player's and hidden ones too, tokens on the battlefield; other colors stay; a card outside the
    // game isn't touched; the mana cost stays (CR 202.1)
    @Test
    fun everyZoneOfEveryPlayer() = scenario(players = 3) {
        bob.hand(golem)
        bob.library(sage)
        carol.graveyard(bear)
        carol.exile(zap)
        carol.battlefield(warded)
        bob.outside(slay)
        alice.hand(herald)
        tint(Color.Blue)
        alice.casts(herald)
        allPass()
        assertEquals(listOf(Color.Blue), colors(golem))
        assertEquals(listOf(Color.White, Color.Blue, Color.Black), colors(sage))
        assertEquals(listOf(Color.Blue, Color.Green), colors(bear))
        assertEquals(listOf(Color.Blue, Color.Red), colors(zap))
        assertEquals(listOf(Color.White, Color.Blue), colors(warded))
        assertEquals(listOf(Color.Blue), colors(tinter))
        assertEquals(listOf(Color.Black), colors(slay))
        assertEquals(listOf(Color.Blue), colors("Plains"))
        assertEquals(listOf(Color.Blue), colors(state.battlefield.single { state.objOrThrow(it).isToken }))
        val chars = view()[card(sage)]!!.characteristics!!
        assertEquals("{W}{B}" to 2, chars.manaCost.toString() to chars.manaValue())
        // What it would be without the effect, and whose effect it is
        val seen = view()[card(sage)]!!.coloredWithAll!!
        assertEquals(listOf(Color.White, Color.Black) to listOf(card(tinter)), seen.otherwise to seen.by)
    }

    // CR 118.9, 601.2h: a colorless card of the chosen color pays for "exile a blue card from your hand"; without the effect it doesn't
    @Test
    fun anyCardPaysAsABlueOne() {
        fun pitch(tinted: Boolean) = scenario(players = 3) {
            bob.hand(zap)
            bob.battlefield("Mountain")
            alice.hand(hush, golem)
            if (tinted) tint(Color.Blue)
            alice.passes()
            bob.casts(zap, target = "carol")
            bob.passes()
            carol.passes()
            val way = CastWay(alternative = Legality.alternativeCosts(Snapshot(state), card(hush), alice.id).single().first.origin)
            if (!tinted) { assertFails { alice.casts(hush, target = zap, way = way, choosing = listOf(golem)) }; return@scenario }
            alice.casts(hush, target = zap, way = way, choosing = listOf(golem))
            allPass()
            expect {
                golem.zone shouldBe Zone.Exile
                zap.zone shouldBe Zone.Graveyard
                carol.life shouldBe 20
            }
        }
        pitch(tinted = true)
        pitch(tinted = false)
    }

    // CR 105.2, 115.1: every creature is black, so there is no nonblack one to target
    @Test
    fun nothingIsNonblack() = scenario(players = 3) {
        bob.battlefield(bear)
        alice.battlefield("Swamp")
        alice.hand(slay)
        tint(Color.Black)
        assertFails { alice.casts(slay, target = bear) }
    }

    // CR 702.16b, 112.1: a red spell is blue too, so protection from blue keeps it from targeting; it is as it was once the Tinter has left (CR 611.3b)
    @Test
    fun protectionSeesTheAddedColorUntilTheTinterLeaves() {
        fun zapping(gone: Boolean) = scenario(players = 3) {
            bob.battlefield(warded)
            alice.battlefield("Mountain")
            alice.hand(zap)
            tint(Color.Blue)
            if (gone) {
                move(tinter, Zone.Hand)
                assertEquals(listOf(Color.Red), colors(zap))
                assertNull(view()[card(zap)]!!.coloredWithAll)
                alice.casts(zap, target = warded)
                allPass()
                assertEquals(1, state.objOrThrow(card(warded)).damage)
            } else assertFails { alice.casts(zap, target = warded) }
        }
        zapping(gone = false)
        zapping(gone = true)
    }

    // CR 707.10, 112.1a: a spell and the copy of a spell on the Stack
    @Test
    fun spellsAndTheirCopies() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(zap, fork)
        tint(Color.Green)
        alice.casts(zap, target = "bob")
        assertEquals(listOf(Color.Red, Color.Green), colors(zap))
        alice.casts(fork, target = zap)
        resolve()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        val copy = state.stack.single { state.obj(it) == null }
        assertEquals(listOf(Color.Red, Color.Green), colors(copy))
        assertEquals(listOf(Color.Red) to listOf(card(tinter)), view()[copy]!!.coloredWithAll!!.let { it.otherwise to it.by })
    }

    // CR 613.7: by timestamp among the color effects: "becomes red" after the Tinter replaces its color, a Tinter after it adds to red
    @Test
    fun aLaterColorEffectReplacesAndALaterTinterAdds() = scenario {
        alice.battlefield(bear, "Mountain", "Island", "Island")
        alice.hand(flush, twin)
        bob.hand(golem)
        tint(Color.Blue)
        alice.casts(flush, target = bear)
        allPass()
        alice.answers(Answer.ColorChoice(Color.Red))
        assertEquals(listOf(Color.Red), colors(bear))
        assertEquals(listOf(Color.Red), view()[card(bear)]!!.coloredWithAll!!.otherwise)
        tint(Color.White, card = twin)
        assertEquals(listOf(Color.White, Color.Red), colors(bear))
        // CR 611.3: several add up
        assertEquals(listOf(Color.White, Color.Blue), colors(golem))
        assertEquals(listOf(card(tinter), card(twin)), view()[card(golem)]!!.coloredWithAll!!.by)
    }

    // CR 608.2c, 105.2: every two cards share the color, so the whole library is milled, and it ends with it (CR 701.17b)
    @Test
    fun theMillstoneMillsTheWholeLibrary() = scenario(players = 3) {
        val library = List(6) { listOf("Island", golem, bear, "Forest", sage) }.flatten()
        bob.library(*library.toTypedArray())
        carol.library(golem, golem)
        alice.battlefield(slab)
        tint(Color.Red)
        alice.activates(slab, target = "bob")
        allPass()
        assertNull(state.pending)
        expect {
            bob.library.size shouldBe 0
            bob.graveyard.size shouldBe 30
            carol.library.size shouldBe 2
        }
        assertTrue(state.stack.isEmpty())
    }

    // CR 700.5: devotion counts mana symbols, which don't change; a count of colors does
    @Test
    fun devotionDoesntChangeAndAColorCountDoes() = scenario {
        alice.battlefield(golem, bear, "Island", "Island")
        alice.hand(hymn, census)
        tint(Color.Blue)
        alice.casts(hymn)
        allPass()
        expect { alice.life shouldBe 20 }
        alice.casts(census)
        allPass()
        expect { alice.life shouldBe 22 }
    }

    // CR 607.2d: entered without its choice (put there by the scenario), no color is chosen and none is added
    @Test
    fun withoutAChosenColorNothingIsAdded() = scenario {
        alice.battlefield(tinter, bear)
        assertEquals(listOf(Color.Green), colors(bear))
        assertEquals(emptyList(), colors(tinter))
        assertNull(view()[card(bear)]!!.coloredWithAll)
    }

    // CR 613.1e, 613.1f, 613.6: "loses all abilities" (layer 6) comes after the colors (layer 5), so the color stays; an effect that takes the
    // ability before it (it becomes a copy of the Bear in layer 1, CR 707.2) ends it
    @Test
    fun onlyLosingTheAbilityBeforeLayer5EndsIt() = scenario {
        alice.battlefield(bear, "Mountain", "Forest", "Plains", "Plains")
        alice.hand(dull, borrow)
        tint(Color.Blue)
        alice.casts(dull, target = tinter)
        allPass()
        assertEquals(listOf(Color.Blue, Color.Green), colors(bear))
        alice.casts(borrow, targets = listOf(tinter, bear))
        allPass()
        assertEquals(listOf(Color.Green), colors(bear))
        assertEquals(listOf(Color.Green), colors(tinter))
    }

    // CR 601.3e, 709.3a: neither half of a colorless split card is a colorless spell while the effect lasts
    @Test
    fun noHalfOfASplitCardIsColorless() {
        fun top(tinted: Boolean) = scenario(players = 3) {
            alice.battlefield(eye)
            alice.library(halves)
            if (tinted) tint(Color.Blue)
            if (tinted) { assertFails { alice.casts(halves) }; return@scenario }
            alice.casts(halves)
            allPass()
            expect { alice.life shouldBe 21 }
        }
        top(tinted = false)
        top(tinted = true)
    }
}
