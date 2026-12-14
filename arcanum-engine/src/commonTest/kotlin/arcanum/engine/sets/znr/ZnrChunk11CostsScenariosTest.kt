package arcanum.engine.sets.znr

import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * The ZNR cards of chunk 11 that give the engine something new, in three players where opponents or "each player" matter: the
 * one-spell limit and tapped nonbasic lands of an Archon, a copy of a permanent spell that becomes a token, "you and target
 * opponent each draw", a sacrifice cost beside a granted death trigger that drains each opponent, and a token-making spell whose
 * indestructible group excludes Angels. Cards whose wording other sets play (counter unless pays, a cost increase for spells that
 * target this creature, sacrificed power as damage) are parser tests only.
 */
class ZnrChunk11CostsScenariosTest {
    private val archon = Cards.invent("Archon of Eldara", "{2}{W}", "Creature — Archon", """
        Flying
        Each player can't cast more than one spell each turn.
        Nonbasic lands your opponents control enter tapped.
    """, "2/3")
    private val spark = Cards.invent("Pocket Spark", "{R}", "Instant", "Pocket Spark deals 1 damage to any target.")
    private val flats = Cards.invent("Dusty Flats", null, "Land", "{T}: Add {C}.")
    private val motor = Cards.invent("Lithoform Motor", "{4}", "Legendary Artifact", """
        {2}, {T}: Copy target activated or triggered ability you control. You may choose new targets for the copy.
        {3}, {T}: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
        {4}, {T}: Copy target permanent spell you control. (The copy becomes a token.)
    """)
    private val ogre = Cards.invent("Tidal Ogre", "{1}{U}", "Creature — Ogre", "", "2/2")
    private val adept = Cards.invent("Farseer Adept", "{2}{W}", "Creature — Kor Wizard", "When this creature enters, you and target opponent each draw a card.", "3/3")
    private val phial = Cards.invent("Relic Phial", "{3}", "Artifact", """
        {2}, {T}, Sacrifice a creature: Draw a card.
        As long as you control a Cleric, this artifact has "Whenever a creature you control dies, each opponent loses 1 life and you gain 1 life."
    """)
    private val chaplain = Cards.invent("Silent Chaplain", "{W}", "Creature — Human Cleric", "", "1/1")
    private val bear = Cards.invent("Ondu Scrapbear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val summons = Cards.inventFaces("ModalDoubleFaced",
        face("Emeral's Summons", "{4}{W}{W}{W}", "Sorcery",
            "Create two 4/4 white Angel Warrior creature tokens with flying. Non-Angel creatures you control gain indestructible until your next turn.", null, null, null),
        face("Emeral Highlands", null, "Land", """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {W}.
        """, null, null, null))
    private val sentinel = Cards.invent("Winged Sentinel", "{2}{W}", "Creature — Angel", "", "2/2")

    // CR 101.2, 601.2: one spell each turn for every player (alice, bob and carol), cast in response to each other; a second is refused
    @Test
    fun archonAllowsEachPlayerOneSpellPerTurn() = scenario(players = 3) {
        alice.battlefield(archon, "Mountain", "Mountain")
        bob.battlefield("Mountain", "Mountain")
        carol.battlefield("Mountain", "Mountain")
        alice.hand(spark, spark)
        bob.hand(spark, spark)
        carol.hand(spark)
        alice.casts(spark, target = "bob")
        assertFailsWith<IllegalArgumentException> { alice.casts(spark, target = "bob") }
        alice.passes()
        bob.casts(spark, target = "carol")
        assertFailsWith<IllegalArgumentException> { bob.casts(spark, target = "carol") }
        bob.passes()
        carol.casts(spark, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 614.1c: the Archon's controller's own nonbasic land enters untapped
    @Test
    fun archonLeavesItsControllersLandsUntapped() = scenario(players = 3) {
        alice.battlefield(archon)
        alice.hand(flats)
        alice.plays(flats)
        expect { flats.tapped shouldBe false }
    }

    // CR 614.1c: nonbasic lands of the Archon's controller's opponents (bob and carol) enter tapped, a basic land doesn't
    @Test
    fun archonTapsEachOpponentsNonbasicLands() = scenario(players = 3) {
        alice.battlefield(archon)
        bob.hand(flats, "Mountain")
        carol.hand(flats)
        turn(active = bob)
        bob.plays(flats)
        expect { flats.tapped shouldBe true }
    }

    // CR 614.1c: the same for the third player
    @Test
    fun archonTapsTheThirdPlayersNonbasicLand() = scenario(players = 3) {
        alice.battlefield(archon)
        carol.hand(flats)
        turn(active = carol)
        carol.plays(flats)
        expect { flats.tapped shouldBe true }
    }

    // CR 614.1c: a basic land of an opponent enters untapped
    @Test
    fun archonLeavesBasicLandsUntapped() = scenario(players = 3) {
        alice.battlefield(archon)
        bob.hand("Mountain")
        turn(active = bob)
        bob.plays("Mountain")
        expect { "Mountain".tapped shouldBe false }
    }

    // CR 707.10, 707.10f: the copy of the creature spell (still on the Stack) resolves as a token; both Ogres enter
    @Test
    fun motorCopiesAPermanentSpellAsAToken() = scenario {
        alice.battlefield(motor, "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(ogre)
        alice.casts(ogre, paying = listOf("Island#0", "Island#1"))
        alice.activates(motor, ability = 2, target = ogre)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == ogre } shouldBe 2
            (0..1).count { card(ogre, it).view.obj?.isToken == true } shouldBe 1
        }
    }

    // CR 608.2c, 115.1: only the targeted opponent (bob) and the caster draw; carol doesn't
    @Test
    fun adeptDrawsForYouAndTheTargetOpponentOnly() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(adept)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        carol.library("Forest", "Forest")
        alice.casts(adept)
        resolveAll()
        if (pending is Decision.Targets) alice.answers(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.hand.size shouldBe 1
            carol.hand.size shouldBe 0
        }
    }

    // CR 602.2b, 603.10a, 118.4: with a Cleric the sacrificed creature's death drains each opponent (bob and carol), and a card is drawn
    @Test
    fun phialDrainsEachOpponentWhenAClericIsInPlay() = scenario(players = 3) {
        alice.battlefield(phial, chaplain, bear, "Plains", "Plains")
        alice.library("Forest")
        alice.activates(phial, choosing = listOf(bear))
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.graveyard has bear
        }
    }

    // CR 613.1f, 603.4 n/a: without a Cleric the Phial has no death trigger: only the card is drawn
    @Test
    fun phialDoesNotDrainWithoutACleric() = scenario(players = 3) {
        alice.battlefield(phial, bear, "Plains", "Plains")
        alice.library("Forest")
        alice.activates(phial, choosing = listOf(bear))
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 111.1, 611.2c: two 4/4 flying Angel Warriors; the non-Angel creature you control gains indestructible, the Angel and the opponent's creature don't
    @Test
    fun summonsMakesAngelsAndProtectsNonAngels() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", bear, sentinel)
        bob.battlefield(ogre)
        alice.hand(summons)
        alice.casts(summons)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Angel Warrior Token" } shouldBe 2
            bear hasKeyword Keyword.Indestructible.kind
            sentinel lacksKeyword Keyword.Indestructible.kind
            ogre lacksKeyword Keyword.Indestructible.kind
        }
    }
}
