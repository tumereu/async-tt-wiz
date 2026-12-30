package arcanum.engine.sets.m15

import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.PlayerId
import arcanum.engine.turn.LoopKey
import arcanum.engine.turn.Loops
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** M15's fix step, played: what the players may know of a card in a hand while and after its mana value is guessed;
 * protection from each color as five abilities, and abilities of one keyword lost by their quality. The cards are invented, with
 * the real cards' oracle text. */
class M15FixesScenariosTest {
    private val sphinx = Cards.invent("Sphinx of Veiled Wagers", "{3}{U}{U}", "Creature — Sphinx", """
        Flying
        Whenever this creature deals combat damage to a player, choose a card in your hand. That player guesses whether the card's mana value is greater than 4. If the player guessed wrong, you may cast the card without paying its mana cost.
    """.trimIndent(), "4/4")
    /** Two cards of which "greater than 4" is true. */
    private val tithe = Cards.invent("Umbral Tithe", "{3}{B}{B}", "Sorcery", "Each opponent loses 3 life.")
    private val colossus = Cards.invent("Quarrystone Colossus", "{5}{R}", "Creature — Giant", "", "6/6")

    /** The game as [viewer] sees it at each point from the open guess on: Alice chose [chosen] of the same hand, Carol says [guess], and Alice
     * doesn't cast the card when she may. Along the way it checks that nothing names the card to Bob or Carol. */
    private fun played(chosen: String, guess: String, viewer: String): List<Pair<String, LoopKey>> {
        val seen = mutableListOf<Pair<String, LoopKey>>()
        scenario(players = 3) {
            alice.battlefield(sphinx)
            alice.hand(tithe, colossus, "Island")
            carol.battlefield("Island")
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(sphinx, defender = "carol")
            advanceTo(TurnStep.DeclareBlockers)
            if (state.priority.holder == null) carol.blocks()
            advanceTo(TurnStep.CombatDamage)
            resolveAll()
            val before = state.deepCopy()
            val hand = before.player(alice.id).hand.toList()
            val card = hand.single { before.objOrThrow(it).definition.faces.first().name == chosen }
            fun look() {
                // CR 701.20a: nothing since the choice showed the card to anyone but Alice (the log is what the steps recorded)
                val since = state.log.drop(before.log.size).map { it.change }
                assertTrue(since.none { it is Change.Shown && it.to != alice.id || (it as? Change.Happened)?.event is GameEvent.Revealed }, "$since")
                for (player in listOf(bob.id, carol.id)) {
                    val visible = Host.visible(state, player)
                    assertTrue(state.player(alice.id).hand.none { it in visible }, "$player sees a card in Alice's hand")
                    assertFalse(chosen in Loops.viewerText(state, player).first, "the position as $player sees it names the card")
                }
                Loops.viewerText(state, PlayerId(viewer)).let { seen += it.first to Host.loopKey(state, PlayerId(viewer)) }
            }
            alice.chooses(chosen)
            val open = decision<Decision.ChooseOption>()
            assertEquals(carol.id, open.player)
            assertEquals(listOf("yes", "no"), open.options)
            assertNull(open.text)
            assertTrue(open.naming.isEmpty() && open.piles == null)
            assertFalse(chosen in open.toString() || card.toString() in open.toString(), "the question names the card")
            look()
            answer(Answer.Option(guess))
            if (guess == "no") {
                assertEquals(alice.id, decision<Decision.May>().player)
                look()
                may(false)
            }
            assertNull(pending)
            look()
            assertEquals(3, state.player(alice.id).hand.size)
        }
        return seen
    }

    private fun assertAlike(guess: String, viewer: String) {
        val one = played(tithe, guess, viewer)
        val other = played(colossus, guess, viewer)
        assertEquals(one.size, other.size)
        one.zip(other).forEachIndexed { i, (a, b) ->
            assertEquals(a.first, b.first, "point $i")
            assertEquals(a.second, b.second, "point $i")
        }
    }

    // CR 402.3, 701.20a: the card isn't revealed: while the guess is open and after it, right or wrong (the card not cast), neither the guesser
    // nor the third player can tell which card of the hand was chosen
    @Test fun theGuesserCantTellWhichCardWasChosenAfterARightGuess() = assertAlike("yes", "carol")
    @Test fun theGuesserCantTellWhichCardWasChosenAfterAWrongGuess() = assertAlike("no", "carol")
    @Test fun theThirdPlayerCantTellWhichCardWasChosenAfterARightGuess() = assertAlike("yes", "bob")
    @Test fun theThirdPlayerCantTellWhichCardWasChosenAfterAWrongGuess() = assertAlike("no", "bob")

    // The same positions differ to the player who chose the card (CR 402.3: her own hand)
    @Test
    fun theChooserKnowsWhichCardItIs() =
        assertNotEquals(played(tithe, "yes", "alice").first().second, played(colossus, "yes", "alice").first().second)

    // ---- Protection from each color: five abilities (CR 702.16h)

    private val saint = Cards.invent("Saint of the Five Lights", "{3}{W}", "Creature — Human Cleric", "Protection from each color", "3/4")
    /** Colorless, so that it can target the saint (CR 702.16b). */
    private val informer = Cards.invent("Brass Informer", "{2}", "Artifact Creature — Construct",
        "Sacrifice this creature: Target creature loses protection from black until end of turn.", "1/1")
    private val rat = Cards.invent("Cellar Gnasher", "{1}{B}", "Creature — Rat", "", "2/2")
    private val raider = Cards.invent("Cinder Raider", "{1}{R}", "Creature — Goblin", "", "2/2")
    private val chimera = Cards.invent("Painted Chimera", "{B}{R}", "Creature — Chimera", "", "3/3")

    private fun Scenario.keywords(name: String) = view()[card(name)]!!.characteristics!!.keywords
    private fun Scenario.protections(name: String): List<Color> = keywords(name).filterIsInstance<Keyword.Protection>()
        .map { ((it.from as ObjectFilter.OfColor).color as ColorRef.Literal).color }

    // CR 702.16f, 702.16h, 613.1f: without the protection from black, only black creatures can block it; the four others stay; all five again next turn
    @Test
    fun losingProtectionFromBlackKeepsTheOtherColors() = scenario(players = 3) {
        alice.battlefield(saint, informer)
        bob.battlefield(rat, raider)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
        assertEquals(Color.all, protections(saint))
        alice.activates(informer, target = saint)
        resolveAll()
        assertEquals(Color.all - Color.Black, protections(saint))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(saint, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(raider to saint) }
        bob.blocks(rat to saint)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertEquals(2, state.objOrThrow(card(saint)).damage)
        advanceTo(TurnStep.Upkeep, 2)
        assertEquals(Color.all, protections(saint))
    }

    // CR 702.16e, 616.1: damage from a source of two of the colors is prevented, with nothing to choose between the abilities
    @Test
    fun damageFromATwoColoredSourceIsPrevented() = scenario {
        alice.battlefield(chimera)
        bob.battlefield(saint)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(chimera)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(saint to chimera)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertNull(pending)
        assertEquals(0, state.objOrThrow(card(saint)).damage)
        expect { chimera.zone shouldBe Zone.Graveyard }
    }

    private val sentinel = Cards.invent("Oathbound Lantern-Keeper", "{1}{W}", "Creature — Human Knight", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """.trimIndent(), "2/2")

    private fun keeperOf(color: Color, left: Int) = scenario {
        alice.battlefield(informer, "Plains", "Plains")
        alice.hand(sentinel)
        alice.casts(sentinel)
        resolveAll()
        answer(Answer.ColorChoice(color))
        alice.activates(informer, target = sentinel)
        resolveAll()
        assertEquals(left, keywords(sentinel).count { it is Keyword.Protection })
    }

    // CR 607.2d, 702.16a: the chosen color is the ability's quality: lost when it is black, kept when it is another
    @Test fun aProtectionFromTheChosenColorIsLostWhenThatIsBlack() = keeperOf(Color.Black, left = 0)
    @Test fun aProtectionFromAnotherChosenColorIsKept() = keeperOf(Color.Red, left = 1)

    private val absorption = Cards.invent("Hue Absorption", "{1}{W}", "Sorcery",
        "Exile target creature an opponent controls. Creatures you control gain protection from each of that creature's colors until end of turn.")

    // CR 702.16i, 608.2h: one protection from each of the exiled creature's colors, black's lost alone
    @Test
    fun protectionFromEachOfACreaturesColorsIsOneForEach() = scenario(players = 3) {
        alice.battlefield(informer, page, "Plains", "Plains")
        alice.hand(absorption)
        carol.battlefield(chimera)
        alice.casts(absorption, target = chimera)
        resolveAll()
        assertEquals(setOf(Color.Black, Color.Red), protections(page).toSet())
        alice.activates(informer, target = page)
        resolveAll()
        assertEquals(listOf(Color.Red), protections(page))
    }

    private val page = Cards.invent("Chalkmarsh Page", "{W}", "Creature — Human", "", "2/2")
    private val halo = Cards.invent("Halo of the Five Lights", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and has protection from each color. This effect doesn't remove Auras.
    """.trimIndent())
    private val respelling = Cards.invent("Subtle Respelling", "{U}", "Instant",
        "Change the text of target permanent by replacing all instances of one color word with another or one basic land type with another until end of turn.")

    // CR 612.2: "each color" holds no color word, so nothing of the protection changes
    @Test
    fun aTextChangeDoesntReachProtectionFromEachColor() = scenario {
        alice.battlefield(page, halo, "Island")
        attach(halo, page)
        alice.hand(respelling)
        alice.casts(respelling, target = halo)
        resolve()
        answer(Answer.Option("color word"))
        answer(Answer.ColorChoice(Color.White))
        answer(Answer.ColorChoice(Color.Blue))
        assertNull(pending)
        assertEquals(Color.all, protections(page))
    }

    private val strider = Cards.invent("Brackwater Strider", "{2}{U}", "Creature — Salamander", "Islandwalk, swampwalk", "2/2")
    private val ebb = Cards.invent("Sudden Ebb Tide", "{U}", "Instant", "Target creature loses islandwalk until end of turn.")

    // CR 702.14a: another landwalk stays
    @Test
    fun losingIslandwalkKeepsSwampwalk() = scenario {
        alice.battlefield(strider, "Island")
        alice.hand(ebb)
        alice.casts(ebb, target = strider)
        resolveAll()
        assertEquals(listOf("Swampwalk"), keywords(strider).map { it.text })
    }
}
