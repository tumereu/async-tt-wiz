package arcanum.engine.sets.akh

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertTrue

/** AKH chunk 03: aftermath split cards, the second half cast from the graveyard and exiled (CR 702.127a). */
class AkhChunk03AftermathScenariosTest {
    private val aftermath = "Aftermath (Cast this spell only from your graveyard. Then exile it.)"
    private val afterwards = CastWay(face = 1)

    private val mockery = Cards.inventFaces("Split",
        face("Mockery", "{2}{R}", "Sorcery",
            "Damage can't be prevented this turn. If a source you control would deal damage this turn, it deals double that damage instead.", null, null, null),
        face("Maiming", "{2}{R}", "Sorcery", "$aftermath\nMaiming deals 2 damage to target creature and 2 damage to target player or planeswalker.", null, null, null))
    private val tortoise = Cards.invent("Dunewalker Tortoise", "{2}{G}", "Creature — Turtle", "", "3/4")
    private val spark = Cards.invent("Sandstorm Spark", "{R}", "Instant", "Sandstorm Spark deals 2 damage to any target.")

    // CR 614.1a, 611.2c: for the rest of the turn the damage of every source Alice controls is doubled, the aftermath half on the Stack too; a
    // source of another player isn't (3 players)
    @Test
    fun mockeryDoublesTheDamageOfYourSourcesOnly() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(mockery)
        bob.battlefield(tortoise)
        carol.battlefield("Mountain")
        carol.hand(spark)
        alice.casts(mockery)
        allPass()
        alice.casts(mockery, way = afterwards, targets = listOf(tortoise, "bob"))
        allPass()
        expect {
            bob.life shouldBe 16
            bob.graveyard has tortoise
            alice.exile has mockery
        }
        alice.passes()
        bob.passes()
        carol.casts(spark, target = "bob")
        allPass()
        expect { bob.life shouldBe 14 }
    }

    private val squalor = Cards.inventFaces("Split",
        face("Squalor", "{2}{B}{B}", "Sorcery", "All creatures get -2/-2 until end of turn.", null, null, null),
        face("Splendor", "{5}{U}{U}", "Sorcery", "$aftermath\nEach opponent chooses a creature they control. You gain control of those creatures.", null, null, null))
    private val crocodile = Cards.invent("Reedbed Crocodile", "{2}{G}", "Creature — Crocodile", "", "3/3")
    private val heron = Cards.invent("Reedbed Heron", "{U}", "Creature — Bird", "", "1/1")
    private val hyena = Cards.invent("Silt Hyena", "{1}{B}", "Creature — Hyena", "", "2/2")
    private val vulture = Cards.invent("Silt Vulture", "{1}{B}", "Creature — Bird", "", "2/1")

    // CR 101.4: each opponent chooses one of their creatures, in turn order; CR 613.1b: Alice controls every chosen creature from then on,
    // each opponent keeps the other (3 players)
    @Test
    fun splendorTakesTheCreatureEachOpponentChose() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.graveyard(squalor)
        bob.battlefield(crocodile, heron)
        carol.battlefield(hyena, vulture)
        alice.casts(squalor, way = afterwards)
        allPass()
        bob.chooses(heron)
        carol.chooses(vulture)
        expect {
            heron.controller shouldBe alice.id
            vulture.controller shouldBe alice.id
            crocodile.controller shouldBe bob.id
            hyena.controller shouldBe carol.id
            alice.exile has squalor
        }
    }

    private val lessen = Cards.inventFaces("Split",
        face("Lessen", "{2}{U}", "Instant", "Counter target spell unless its controller pays {3}.", null, null, null),
        face("Wreckage", "{2}{R}", "Sorcery", "$aftermath\nUp to three target lands don't untap during their controller's next untap step.", null, null, null))

    // CR 502.3, 611.2: each target land stays tapped through its own controller's next untap step, then untaps as usual; the lands not
    // targeted untap (3 players)
    @Test
    fun wreckageKeepsEachLandTappedThroughItsControllersNextUntapStep() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.graveyard(lessen)
        alice.library("Mountain", "Mountain")
        bob.battlefield("Forest", "Plains", tapped = true)
        bob.library("Mountain", "Mountain")
        carol.battlefield("Island", "Swamp", tapped = true)
        carol.library("Mountain", "Mountain")
        alice.casts(lessen, way = afterwards, targets = listOf("Forest", "Island"))
        allPass()
        expect { alice.exile has lessen }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            card("Forest").tapped shouldBe true
            card("Plains").tapped shouldBe false
            card("Island").tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect {
            card("Island").tapped shouldBe true
            card("Swamp").tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { card("Forest").tapped shouldBe false }
    }

    private val pledge = Cards.inventFaces("Split",
        face("Pledge", "{3}{U}", "Instant", "Put target spell or nonland permanent into its owner's library second from the top.", null, null, null),
        face("Memoir", "{4}{U}{U}", "Sorcery", "$aftermath\nEach player shuffles their hand and graveyard into their library, then draws seven cards.", null, null, null))
    private val acolyte = Cards.invent("Ibis Acolyte", "{1}{U}", "Creature — Bird Cleric", "", "2/2")

    // CR 401.4, 608.2b: the creature spell leaves the Stack for its owner's library, second from the top; it never resolves
    @Test
    fun pledgePutsASpellSecondFromTheTopOfItsOwnersLibrary() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(acolyte)
        alice.library("Plains", "Swamp", "Forest")
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(pledge)
        alice.casts(acolyte)
        alice.passes()
        bob.casts(pledge, target = acolyte)
        allPass()
        expect {
            alice.library.names.take(4) shouldBe listOf("Plains", acolyte, "Swamp", "Forest")
            alice.battlefield lacks acolyte
            bob.graveyard has pledge
        }
    }

    private val slash = Cards.inventFaces("Split",
        face("Slash", "{1}{R}", "Sorcery", "Slash deals 4 damage to target creature.", null, null, null),
        face("Tatters", "{X}{B}{B}", "Sorcery", "$aftermath\nEach opponent loses X life.", null, null, null))

    // CR 107.3a, 601.2b: X is announced as the aftermath half is cast from the graveyard; each opponent loses that much (3 players)
    @Test
    fun tattersFromTheGraveyardMakesEachOpponentLoseX() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(slash)
        alice.casts(slash, way = afterwards, x = 2)
        allPass()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
            alice.exile has slash
        }
    }

    private val fated = Cards.inventFaces("Split",
        face("Fated", "{1}{B}", "Instant", "Target creature gets +1/+0 and gains indestructible until end of turn.", null, null, null),
        face("Entice", "{3}{G}", "Sorcery", "$aftermath\nAll creatures able to block target creature this turn do so.", null, null, null))
    private val charger = Cards.invent("Gilded Charger", "{2}{W}", "Creature — Horse", "", "2/2")
    private val sentry = Cards.invent("Tomb Sentry", "{1}{W}", "Creature — Zombie", "", "1/1")
    private val ambusher = Cards.invent("Sandstorm Ambusher", "{1}{W}", "Creature — Human Soldier", "Flash", "1/1")

    // CR 509.1c, 611.2c: the requirement is a rule of the game, not a characteristic: a creature that arrives after Entice resolved must block
    // the target too (audit unsure: false alarm)
    @Test
    fun aCreatureThatArrivesAfterEnticeMustBlockTheTargetToo() = scenario {
        alice.battlefield(charger, "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(fated)
        bob.battlefield(sentry, "Plains", "Plains")
        bob.hand(ambusher)
        alice.casts(fated, way = afterwards, target = charger)
        allPass()
        alice.passes()
        bob.casts(ambusher)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(charger)
        allPass()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { it.blocks.map { b -> b.blocker }.toSet() == setOf(card(sentry), card(ambusher)) }, "$options")
    }

    private val forward = Cards.inventFaces("Split",
        face("Forward", "{2}{R}", "Instant", "Target creature gets +X/+0 until end of turn, where X is its power.", null, null, null),
        face("Triumph", "{2}{W}", "Sorcery", "$aftermath\nTarget creature gains double strike until end of turn.", null, null, null))
    private val brawler = Cards.invent("Sunbaked Brawler", "{1}{R}", "Creature — Human Warrior", "", "3/2")

    // CR 608.2h: X is the target creature's power as Forward resolves (the audit's misread: this spell's own power, so +0/+0); then
    // Triumph from the graveyard gives it double strike (CR 702.4b)
    @Test
    fun forwardAddsTheTargetsPowerAndTriumphGivesDoubleStrike() = scenario {
        alice.battlefield(brawler, "Mountain", "Mountain", "Mountain", "Plains", "Plains", "Plains")
        alice.hand(forward)
        alice.casts(forward, target = brawler, paying = listOf("Mountain", "Mountain", "Mountain"))
        allPass()
        expect {
            brawler.power shouldBe 6
            brawler.toughness shouldBe 2
        }
        alice.casts(forward, way = afterwards, target = brawler)
        allPass()
        expect {
            brawler hasKeyword Keyword.DoubleStrike.kind
            brawler.power shouldBe 6
            alice.exile has forward
        }
    }
}
