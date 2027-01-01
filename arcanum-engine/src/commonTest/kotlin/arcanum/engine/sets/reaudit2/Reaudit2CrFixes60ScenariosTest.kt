package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 60, played: no token that's a copy of an instant or sorcery card (CR 111.5), where a spell's own flash,
 * "can't be copied" and an ability returning its card later work (113.6e, g, m), "targets only a single …" of a target that has left (115.9b, c), damage to
 * what is no creature, planeswalker or battle (120.1a), who chooses once damage is redirected (616.1f) and creature types an effect sets (205.1a, b).
 * The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes60ScenariosTest {
    private val bear = Cards.invent("Hollow Bear C60", "{1}{G}", "Creature — Bear", "", "2/2")
    private val plusOne = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.tokens() = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }.map { nameOf(it) }
    private fun Scenario.subtypes(name: String) = view()[target(name).let { (it as TargetRef.Object).id }]!!.characteristics!!.subtypes

    // ---- 1. A token that would be a copy of an instant or sorcery card

    private val echo = Cards.invent("Archive Echo C60", "{3}{U}", "Sorcery", "Exile target card from your graveyard. Create a token that's a copy of that card.")
    private val notion = Cards.invent("Passing Notion C60", "{U}", "Instant", "Draw a card.")
    private val uprising = Cards.invent("Warren Rising C60", "{2}{R}", "Sorcery", "Create two 1/1 red Goblin creature tokens.")
    private val doubler = Cards.invent("Twin Season C60", "{3}{G}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")
    private val witness = Cards.invent("Token Witness C60", "{2}", "Artifact", "Whenever one or more tokens enter, you gain 1 life.")

    // CR 111.5, 304.4, 307.4: of a creature card a token is created (two with the doubling), of an instant or sorcery card none, and nothing sees one enter
    @Test
    fun noTokenCopiesAnInstantOrSorceryCard() = listOf(notion to 0, uprising to 0, bear to 2).forEach { (card, made) ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(doubler, witness)
            alice.graveyard(card)
            alice.hand(echo)
            alice.castsWithoutCosts(echo, target = card)
            playOut()
            assertEquals(List(made) { card }, tokens(), card)
            assertEquals(if (made > 0) 21 else 20, alice.life, card)
            expect { alice.exile has card }
        }
    }

    private val rebuke = Cards.inventFaces("ModalDoubleFaced",
        OracleCard(name = "Tidal Rebuff C60", manaCost = "{1}{U}", typeLine = "Instant", text = "Counter target spell."),
        OracleCard(name = "Rebuff Grotto C60", manaCost = null, typeLine = "Land", text = "{T}: Add {U}."))
    private val mirror = Cards.invent("Land Mirror C60", "{2}{G}", "Sorcery", "Create a token that's a copy of target land.")

    // CR 707.8a: a copy of the permanent with its land face up is a land with that face up; CR 111.5, 712.8a: the card in exile is the instant
    @Test
    fun aDoubleFacedCardIsCopiedAsTheFaceItHasThere() = scenario(players = 3) {
        libraries()
        alice.hand(rebuke, mirror)
        alice.plays(rebuke, face = 1)
        alice.castsWithoutCosts(mirror, target = "Rebuff Grotto C60")
        playOut()
        assertEquals(1, tokens().size)
        assertEquals(1, state.objOrThrow(state.battlefield.last()).face)
    }

    @Test
    fun aDoubleFacedCardElsewhereIsItsFrontFace() = scenario(players = 3) {
        libraries()
        alice.graveyard(rebuke)
        alice.hand(echo)
        alice.castsWithoutCosts(echo, target = rebuke)
        playOut()
        assertEquals(emptyList<String?>(), tokens())
    }

    // ---- 2. "This spell has flash as long as …"

    private val wraith = Cards.invent("Veil Wraith C60", "{1}{B}", "Creature — Spirit", "Whenever you cast another spell that has flash, you draw a card.", "2/1")
    private val escort = Cards.invent("Ghostly Escort C60", "{3}{W}", "Creature — Spirit", "This spell has flash as long as you control a Spirit.", "2/2")

    // CR 113.6e: the spell has flash on the Stack while its condition holds, so the trigger sees it; the permanent doesn't have it
    @Test
    fun aSpellsOwnFlashIsThereOnTheStackOnly() = scenario(players = 3) {
        libraries()
        alice.battlefield(wraith, "Plains", "Plains", "Plains", "Plains")
        alice.hand(escort)
        alice.casts(escort)
        expect { escort hasKeyword Keyword.Flash.kind }
        allPass()
        expect { alice.hand.size shouldBe 1 }
        playOut()
        expect {
            alice.battlefield has escort
            escort lacksKeyword Keyword.Flash.kind
        }
    }

    // Without the Spirit neither, though another player controls one ("you" is the spell's controller)
    @Test
    fun aSpellHasNoFlashWithoutItsCondition() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.battlefield(wraith)
        alice.hand(escort)
        alice.casts(escort)
        expect { escort lacksKeyword Keyword.Flash.kind }
    }

    // ---- 3. "This spell can't be copied." on a permanent spell

    private val wyrm = Cards.invent("Lone Wyrm C60", "{3}{R}", "Creature — Dragon", "This spell can't be copied.", "4/4")
    private val lattice = Cards.invent("Lattice Double C60", "{1}{U}", "Instant", "Copy target permanent spell you control.")

    // CR 113.6g, 707.10
    @Test
    fun aPermanentSpellThatCantBeCopiedIsnt() = listOf(wyrm to 0, bear to 1).forEach { (spell, copies) ->
        scenario(players = 3) {
            alice.hand(spell, lattice)
            alice.castsWithoutCosts(spell)
            alice.castsWithoutCosts(lattice, target = spell)
            playOut()
            assertEquals(List(copies) { spell }, tokens(), spell)
        }
    }

    // ---- 4. An ability that returns its card at the next end step

    private val stalker = Cards.invent("Gravebound Prowler C60", "{2}{B}", "Creature — Zombie",
        "{3}{B}: Return this card from your graveyard to the battlefield at the beginning of the next end step.", "3/2")
    private val swamps = Array(4) { "Swamp" }

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && state.obj(it.source)?.let { o -> nameOf(o) } == name }

    // CR 113.6m: the effect creates a delayed trigger that moves the card out of the graveyard: the ability works there only
    @Test
    fun anAbilityReturningItsCardLaterWorksInTheGraveyard() = scenario(players = 3) {
        libraries()
        alice.battlefield(*swamps)
        alice.graveyard(stalker)
        assertTrue(canActivate(alice, stalker))
        alice.activates(stalker)
        playOut()
        expect { alice.graveyard has stalker }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.battlefield has stalker }
    }

    @Test
    fun andNotOnTheBattlefield() = scenario(players = 3) {
        alice.battlefield(stalker, *swamps)
        assertFalse(canActivate(alice, stalker))
    }

    // ---- 5. "Targets only a single …" of a target that has left

    private val murder = Cards.invent("Clean Kill C60", "{1}{B}", "Instant", "Destroy target creature.")
    private val mark = Cards.invent("Marked Bolt C60", "{R}", "Instant", "This spell deals 1 damage to target player.")
    private val kiss = Cards.invent("Thief's Whisper C60", "{1}{R}{R}", "Instant", "Gain control of target spell that targets only a single permanent or player. Draw a card.")
    private val altar = Cards.invent("Plain Altar C60", "{1}", "Artifact", "Sacrifice a creature: You gain 1 life.")

    // CR 115.9b, c, 608.2b: the Bear gone, the spell targets nothing that counts, so it is no legal target any more and nothing of the Whisper is done
    @Test
    fun aTargetThatHasLeftIsIgnored() = listOf(true, false).forEach { sacrificed ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(bear, altar)
            alice.hand(kiss)
            bob.hand(murder)
            bob.castsWithoutCosts(murder, target = bear)
            alice.castsWithoutCosts(kiss, target = murder)
            if (sacrificed) alice.activatesWithoutCosts(altar).also { move(bear, arcanum.api.Zone.Graveyard) }
            playOut()
            assertEquals(if (sacrificed) 0 else 1, alice.hand.size, "sacrificed: $sacrificed")
        }
    }

    // CR 115.9b: a player still in the game counts
    @Test
    fun aTargetedPlayerCounts() = scenario(players = 3) {
        libraries()
        alice.hand(kiss)
        bob.hand(mark)
        bob.castsWithoutCosts(mark, target = "carol")
        alice.castsWithoutCosts(kiss, target = mark)
        playOut()
        assertEquals(1, alice.hand.size)
    }

    // ---- 6. Damage to what isn't a creature, planeswalker or battle any more

    private val warden = Cards.invent("Ember Sentinel C60", "{2}{R}", "Creature — Elemental", "Lifelink\nWhenever another creature attacks, this creature deals 1 damage to it.", "2/2")
    private val verdict = Cards.invent("Gilded Verdict C60", "{1}{W}", "Instant",
        "Target creature becomes a Treasure artifact with \"{T}, Sacrifice this artifact: Add one mana of any color\" and loses all other card types and abilities.")

    // CR 120.1a, 120.3f: no damage is dealt to the artifact: no life is gained and it isn't damaged; to a creature 1 is
    @Test
    fun noDamageIsDealtToAnArtifact() = listOf(true, false).forEach { turned ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(warden)
            bob.battlefield(bear)
            if (turned) bob.hand(verdict)
            turn(1, active = bob, step = TurnStep.BeginningOfCombat)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(bear, defender = "alice")
            if (turned) bob.castsWithoutCosts(verdict, target = bear)
            playOut()
            assertEquals(if (turned) 20 else 21, alice.life, "turned: $turned")
            assertEquals(if (turned) 0 else 1, state.objOrThrow(card(bear)).damage, "turned: $turned")
        }
    }

    // ---- 7. A choice to draw more cards than one may

    private val archivist = Cards.invent("Veiled Librarian C60", "{1}{U}{U}", "Creature — Human", "Each opponent can't draw more than one card each turn.", "2/2")
    private val savant = Cards.invent("Tidewell Reader C60", "{1}{U}", "Creature — Merfolk", "When this creature enters, you may draw two cards. If you do, you lose 2 life.", "1/3")
    private val looter = Cards.invent("Tidewell Sifter C60", "{1}{U}", "Creature — Merfolk", "When this creature enters, you may draw two cards, then discard a card.", "1/3")

    // CR 121.2b: Alice could draw one of the two, but can't choose to draw two: she isn't asked; Bob, the Librarian's controller, may
    @Test
    fun whoCantDrawThatManyCantChooseTo() = listOf(savant, looter).forEach { card ->
        listOf(true, false).forEach { limited ->
            scenario(players = 3) {
                libraries()
                bob.battlefield(archivist)
                val caster = if (limited) alice else bob
                caster.hand(card, "Plains")
                turn(1, active = caster)
                caster.castsWithoutCosts(card)
                resolveStack()
                assertEquals(!limited, pending is Decision.May, "$card, limited: $limited")
                if (!limited) return@scenario
                assertEquals(1, alice.hand.size, card)
                assertEquals(20, alice.life, card)
            }
        }
    }

    // ---- 8. Who chooses after damage is redirected

    private val brand = Cards.invent("Scapegoat Brand C60", "{2}{W}", "Enchantment — Aura", "Enchant creature\nAll damage that would be dealt to you is dealt to enchanted creature instead.")
    private val drinker = Cards.invent("Venom Drinker C60", "{3}{B}", "Creature — Horror", "If damage would be dealt to this creature, prevent that damage and put that many +1/+1 counters on it.", "3/3")
    private val blast = Cards.invent("Quarry Blast C60", "{3}{R}", "Instant", "This spell deals 4 damage to target player.")

    // CR 616.1, 616.1f, 614.9: the damage would now be dealt to Bob's creature: Bob chooses between its ability and its shield counter, not Alice
    @Test
    fun theNewRecipientsControllerChooses() = scenario(players = 3) {
        bob.battlefield(drinker, counters = listOf(CounterKind.Shield to 1))
        alice.battlefield(brand)
        attach(brand, drinker)
        carol.hand(blast)
        carol.castsWithoutCosts(blast, target = "alice")
        allPass()
        val choice = decision<Decision.ChooseReplacement>()
        assertEquals(bob.id, choice.player)
        answer(Answer.Replacement(choice.options.first { it.source == card(drinker) && "+1/+1" in it.text.orEmpty() }.index))
        playOut()
        assertEquals(20, alice.life)
        assertEquals(4, state.objOrThrow(card(drinker)).counters(plusOne))
        assertEquals(1, state.objOrThrow(card(drinker)).counters(CounterKind.Shield))
    }

    // ---- 9, 10. Creature types an effect sets

    private val goblin = Cards.invent("Ridge Goblin C60", "{R}", "Creature — Goblin", "", "1/1")
    private val drumlord = Cards.invent("Goblin Drummer C60", "{1}{R}", "Creature — Orc", "Goblins you control get +1/+1.", "1/3")
    private val wings = Cards.invent("Hour of Scales C60", "{4}{R}{R}", "Sorcery", "All creatures you control become 4/4 Dragon creatures with flying until end of turn.")
    private val engine = Cards.invent("Obelisk Golem C60", "{4}", "Artifact Creature — Golem",
        "{3}: This artifact becomes a 9/9 Phyrexian Construct artifact creature, loses all abilities, and gains indestructible.", "2/2")
    private val golems = Cards.invent("Golem Foreman C60", "{2}", "Artifact", "Golems you control get +1/+1.")

    // CR 205.1a: only Dragons now
    @Test
    fun creaturesBecomeOnlyTheNewCreatureType() = scenario(players = 3) {
        alice.battlefield(goblin, drumlord)
        bob.battlefield(bear)
        alice.hand(wings)
        alice.castsWithoutCosts(wings)
        playOut()
        assertEquals(listOf(Subtype("Dragon")), subtypes(goblin))
        assertEquals(listOf(Subtype("Bear")), subtypes(bear))
        expect { goblin.power shouldBe 4; goblin.toughness shouldBe 4 }
    }

    // CR 205.1b: "[creature types] artifact creature" replaces its creature types
    @Test
    fun anArtifactCreaturesTypesAreReplaced() = scenario(players = 3) {
        alice.battlefield(engine, golems)
        expect { engine.power shouldBe 3 }
        alice.activatesWithoutCosts(engine)
        playOut()
        assertEquals(listOf(Subtype("Phyrexian"), Subtype("Construct")), subtypes(engine))
        expect { engine.power shouldBe 9; engine.toughness shouldBe 9 }
    }
}
