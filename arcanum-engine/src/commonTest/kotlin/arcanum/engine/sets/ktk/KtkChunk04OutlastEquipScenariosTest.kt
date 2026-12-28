package arcanum.engine.sets.ktk

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** KTK chunk 04: an equip cost that depends on the target, outlast, a counter the target had, two graveyard replacements in one, free noncreature
 * spells and two planeswalkers. */
class KtkChunk04OutlastEquipScenariosTest {
    private val recruit = Cards.invent("Dunewatch Recruit", "{1}{W}", "Creature — Human", "", "2/2")
    private val golem = Cards.invent("Dunewatch Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val scroll = Cards.invent("Dunewatch Scroll", "{4}{U}", "Sorcery", "Draw two cards.")
    private val zap = Cards.invent("Dunewatch Zap", "{R}", "Instant", "Dunewatch Zap deals 3 damage to any target.")
    private val compulsion = Cards.invent("Dunewatch Compulsion", "{B}", "Sorcery", "Target player discards two cards.")
    private val denial = Cards.invent("Dunewatch Denial", "{U}", "Instant", "Counter target spell.")
    private val grinder = Cards.invent("Dunewatch Grinder", "{U}", "Sorcery", "Target player mills two cards.")
    private val mustering = Cards.invent("Dunewatch Mustering", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val spareBlade = Cards.invent("Dunewatch Spare Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {3}")

    private val blade = Cards.invent("Hollowflame Blade", "{1}", "Artifact — Equipment",
        "Equipped creature gets +2/+2.\nEquip {3}\nThis Equipment's equip ability costs {2} less to activate if it targets a colorless creature.")
    private val throne = Cards.invent("Wyrmbanner Throne", "{4}", "Legendary Artifact — Equipment",
        "Equipped creature has defender and \"{2}, {T}: Other creatures you control gain trample and get +X/+X until end of turn, where X is this creature's power.\"\nEquip {3}")
    private val herald = Cards.invent("Steppe Herald", "{W}", "Creature — Human Soldier",
        "Outlast {2}{W} ({2}{W}, {T}: Put a +1/+1 counter on this creature. Outlast only as a sorcery.)\n" +
            "Whenever you activate this creature's outlast ability, create a 1/1 white Warrior creature token.", "1/2")
    private val falconer = Cards.invent("House Falconer", "{2}{W}", "Creature — Human Soldier",
        "Outlast {W} ({W}, {T}: Put a +1/+1 counter on this creature. Outlast only as a sorcery.)\n" +
            "Each creature you control with a +1/+1 counter on it has flying.", "2/3")
    private val captain = Cards.invent("Tuskward Captain", "{2}{G}", "Creature — Human Warrior",
        "Outlast {G} ({G}, {T}: Put a +1/+1 counter on this creature. Outlast only as a sorcery.)\n" +
            "Each creature you control with a +1/+1 counter on it has trample.", "2/3")
    private val due = Cards.invent("Serpent's Due", "{4}{B}{B}", "Sorcery",
        "Destroy target creature. If that creature had a +1/+1 counter on it, create a 1/1 green Snake creature token.")
    private val orsa = Cards.invent("Orsa, the Vanguard", "{W}{B}{G}", "Legendary Creature — Human Soldier",
        "Whenever Orsa attacks, put a +1/+1 counter on another target tapped creature you control.\n" +
            "If a nontoken creature an opponent owns would die or a creature card not on the battlefield would be put into an opponent's graveyard, exile that card instead.", "4/4")
    private val ansa = Cards.invent("Ansa, Enlightened Master", "{3}{U}{R}{W}", "Legendary Creature — Human Monk",
        "First strike, hexproof\nWhenever Ansa attacks, exile the top four cards of your library. Until end of turn, you may cast noncreature spells from among those cards without paying their mana costs.", "3/2")
    private val orhan = Cards.invent("Orhan, the Dragonvoiced", "{3}{R}{R}", "Legendary Planeswalker — Sarkhan", """
        [+1]: Until end of turn, Orhan becomes a legendary 4/4 red Dragon creature with flying, indestructible, and haste. (He doesn't lose loyalty while he's not a planeswalker.)
        [−3]: Orhan deals 4 damage to target creature.
        [−6]: You get an emblem with "At the beginning of your draw step, draw two additional cards" and "At the beginning of your end step, discard your hand."
    """.trimIndent(), loyalty = "4")
    private val loric = Cards.invent("Loric, Solemn Visitor", "{2}{W}{B}", "Legendary Planeswalker — Sorin", """
        [+1]: Until your next turn, creatures you control get +1/+0 and gain lifelink.
        [−2]: Create a 2/2 black Vampire creature token with flying.
        [−6]: You get an emblem with "At the beginning of each opponent's upkeep, that player sacrifices a creature of their choice."
    """.trimIndent(), loyalty = "4")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.untappedLands(name: String): Int = state.battlefield.count { id ->
        state.obj(id)!!.let { nameOf(it) == name && !it.tapped } }

    // CR 601.2f, 602.2b: {1} for a colorless creature, {3} for any other, and only for this Equipment's own equip ability
    @Test
    fun bladeIsCheaperToEquipToAColorlessCreature() {
        for ((equipment, creature, paid) in listOf(Triple(blade, golem, 1), Triple(blade, recruit, 3), Triple(spareBlade, golem, 3))) scenario {
            alice.battlefield(blade, spareBlade, golem, recruit, *lands("Plains", 4))
            alice.activates(equipment, target = creature)
            allPass()
            assertEquals(4 - paid, untappedLands("Plains"), "$equipment to $creature")
            expect { creature.power shouldBe if (equipment == blade) 4 else 3 }
        }
    }

    // CR 702.6a: one {1} is enough when the target is colorless
    @Test
    fun bladeEquipsAColorlessCreatureWithOneLand() = scenario {
        alice.battlefield(blade, golem, "Plains")
        alice.activates(blade, target = golem)
        allPass()
        expect { golem.power shouldBe 4; golem.toughness shouldBe 4 }
    }

    // CR 113.1a, 608.2h, 611.2c: X is the equipped creature's power as the ability resolves; that creature itself gets nothing
    @Test
    fun throneSharesTheEquippedCreaturesPower() = scenario(players = 3) {
        alice.battlefield(throne, orsa, recruit, golem, "Plains", "Plains")
        bob.battlefield(herald)
        attach(throne, orsa)
        expect { orsa hasKeyword Keyword.Defender.kind }
        alice.activates(orsa)
        allPass()
        expect {
            recruit.power shouldBe 6; recruit.toughness shouldBe 6; recruit hasKeyword Keyword.Trample.kind
            golem.power shouldBe 6
            orsa.power shouldBe 4; orsa lacksKeyword Keyword.Trample.kind; orsa.tapped shouldBe true
            herald.power shouldBe 1
        }
    }

    // CR 603.2, 602.2: activating it triggers, before the counter is put on; another creature's outlast doesn't; CR 702.107a: only as a sorcery
    @Test
    fun heraldMakesAWarriorAsItsOutlastIsActivated() = scenario(players = 3) {
        alice.battlefield(herald, falconer, *lands("Plains", 4))
        alice.activates(falconer)
        resolveAll()
        assertEquals(0, tokens("Warrior Token").size)
        alice.activates(herald)
        resolve()
        assertEquals(1, tokens("Warrior Token").size)
        expect { herald.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0 }
        resolveAll()
        expect {
            herald.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            herald.tapped shouldBe true
            herald hasKeyword Keyword.Flying.kind
        }
    }

    // CR 604.1, 611.3a: whichever creatures you control have a counter at the moment, the creature with the ability included
    @Test
    fun outlastersShareTheirAbilityWithCreaturesWithCounters() = scenario {
        alice.battlefield(falconer, captain, "Plains", "Forest")
        alice.battlefield(recruit, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield(golem, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        expect {
            for (kind in listOf(Keyword.Flying.kind, Keyword.Trample.kind)) {
                recruit hasKeyword kind; falconer lacksKeyword kind; golem lacksKeyword kind
            }
        }
        alice.activates(captain)
        resolveAll()
        expect {
            captain.power shouldBe 3
            captain hasKeyword Keyword.Trample.kind; captain hasKeyword Keyword.Flying.kind
            falconer lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 608.2h: the counter the creature had as it last existed on the battlefield
    @Test
    fun dueMakesASnakeOnlyForACreatureThatHadACounter() {
        for (count in listOf(0, 1)) scenario {
            alice.battlefield(*lands("Swamp", 6))
            alice.hand(due)
            bob.battlefield(recruit, counters = listOf(CounterKind.PowerToughness(1, 1) to count).filter { it.second > 0 })
            alice.casts(due, target = recruit)
            allPass()
            assertEquals(count, tokens("Snake Token").size)
            expect { bob.graveyard has recruit }
        }
    }

    // CR 608.2c: "had" asks about the creature, not whether it was destroyed; CR 608.2b: with its target gone the spell does nothing
    @Test
    fun dueLooksAtAnIndestructibleCreatureToo() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(due)
        bob.battlefield(recruit, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        effect(bob, Mechanic.GainAbilities(listOf(Keyword.Indestructible)), on = listOf(recruit))
        alice.casts(due, target = recruit)
        allPass()
        assertEquals(1, tokens("Snake Token").size)
        expect { recruit.zone shouldBe Zone.Battlefield }
    }

    @Test
    fun dueDoesNothingWithItsTargetGone() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(due)
        bob.battlefield(golem, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield("Mountain")
        bob.hand(zap)
        alice.casts(due, target = golem)
        alice.passes()
        bob.casts(zap, target = golem)
        resolveAll()
        assertEquals(0, tokens("Snake Token").size)
        expect { bob.graveyard has golem }
    }

    // CR 614.1a, 700.4: a creature an opponent owns is exiled whoever controls it; your own goes to your graveyard
    @Test
    fun orsaExilesCreaturesOpponentsOwn() = scenario(players = 3) {
        alice.battlefield(orsa, falconer, *lands("Mountain", 3))
        alice.hand(zap, zap, zap)
        bob.battlefield(recruit)
        carol.battlefield(captain)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(captain), duration = Duration.Indefinitely)
        for (creature in listOf(recruit, captain, falconer)) {
            alice.casts(zap, target = creature)
            resolveAll()
        }
        expect {
            bob.exile has recruit; bob.graveyard.isEmpty()
            carol.exile has captain; carol.graveyard.isEmpty()
            alice.graveyard has falconer; alice.exile.isEmpty()
        }
    }

    // CR 603.6c, 614.6: a creature exiled instead didn't die; a card you own that an opponent controls isn't theirs
    @Test
    fun orsaLeavesYourOwnCreatureAnOpponentControls() = scenario(players = 3) {
        alice.battlefield(orsa, recruit, "Mountain")
        alice.hand(zap)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(recruit), duration = Duration.Indefinitely)
        alice.casts(zap, target = recruit)
        resolveAll()
        expect { alice.graveyard has recruit; alice.exile.isEmpty() }
    }

    // CR 614.1a, 404.1: creature cards discarded, milled or countered are exiled, other cards aren't, and neither are your own
    @Test
    fun orsaExilesCreatureCardsFromHandAndLibrary() = scenario(players = 3) {
        alice.battlefield(orsa, "Swamp", "Island", "Island")
        alice.hand(compulsion, grinder, grinder)
        alice.library(golem, "Plains", "Plains")
        bob.hand(recruit, scroll)
        carol.library(falconer, "Forest", "Forest")
        alice.casts(compulsion, target = "bob")
        resolveAll()
        alice.casts(grinder, target = "carol")
        resolveAll()
        alice.casts(grinder, target = "alice")
        resolveAll()
        expect {
            bob.exile has recruit; bob.exile lacks scroll; bob.graveyard has scroll
            carol.exile has falconer; carol.graveyard has "Forest"; carol.graveyard lacks falconer
            alice.graveyard has golem; alice.exile.isEmpty()
        }
    }

    // CR 701.6a: a countered creature spell is a creature card on the Stack, a countered sorcery isn't
    @Test
    fun orsaExilesACounteredCreatureSpell() {
        for (spell in listOf(golem, mustering)) scenario {
            alice.battlefield(orsa, "Island")
            alice.hand(denial)
            bob.battlefield("Plains", "Plains")
            bob.hand(spell)
            turn(number = 2, active = bob)
            bob.casts(spell)
            bob.passes()
            alice.casts(denial, target = spell)
            resolveAll()
            expect { (if (spell == golem) bob.exile else bob.graveyard) has spell }
        }
    }

    // CR 601.3e, 118.9, 305.9: noncreature spells only, no land, at their usual times, and only this turn
    @Test
    fun ansaCastsNoncreatureSpellsForFree() = scenario {
        alice.battlefield(ansa)
        alice.library(scroll, golem, "Island", zap, "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.library("Plains", "Plains", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ansa)
        resolveAll()
        expect { for (exiled in listOf(scroll, golem, "Island", zap)) alice.exile has exiled }
        assertEquals(listOf<String?>(zap), castable(), "a sorcery waits for a main phase")
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(setOf<String?>(zap, scroll), castable().toSet())
        alice.casts(scroll)
        resolveAll()
        expect { alice.hand.size shouldBe 2; alice.graveyard has scroll; alice.exile has golem }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertTrue(zap !in castable(), "the permission ended with the turn")
    }

    // CR 205.1a, 306.8, 120.3c: as a creature that isn't a planeswalker he loses no loyalty to damage, and is himself again next turn
    @Test
    fun orhanAttacksAsADragon() = scenario {
        alice.battlefield(orhan, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Mountain")
        alice.hand(zap)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        alice.activates(orhan)
        allPass()
        alice.casts(zap, target = orhan)
        resolveAll()
        expect {
            orhan.types shouldBe listOf(CardType.Creature)
            orhan.subtypes.map { it.toString() }.any { "Sarkhan" in it } shouldBe false
            orhan.colors shouldBe listOf(Color.Red)
            orhan.power shouldBe 4; orhan.toughness shouldBe 4
            for (kind in listOf(Keyword.Flying.kind, Keyword.Indestructible.kind, Keyword.Haste.kind)) orhan hasKeyword kind
            orhan.counters(CounterKind.Loyalty) shouldBe 5
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(orhan)
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(16, bob.life)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { orhan.types shouldBe listOf(CardType.Planeswalker); orhan.counters(CounterKind.Loyalty) shouldBe 5 }
    }

    // CR 114.3: one emblem with both abilities, each only on its owner's turn
    @Test
    fun orhansEmblemDrawsAndDiscards() = scenario {
        alice.battlefield(orhan, counters = listOf(CounterKind.Loyalty to 6))
        alice.hand(zap)
        alice.library(*lands("Plains", 6))
        bob.hand(scroll)
        bob.library(*lands("Plains", 6))
        alice.activates(orhan, ability = 2)
        allPass()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.hand.isEmpty(); alice.graveyard has zap }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect { bob.hand.size shouldBe 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.hand.size shouldBe 3 }
    }

    // CR 611.2a, 611.2c: the creatures controlled as it resolves, through every opponent's turn, until your next turn begins
    @Test
    fun loricsBlessingLastsUntilYourNextTurn() = scenario(players = 3) {
        alice.battlefield(loric, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(recruit, "Plains")
        alice.hand(mustering)
        alice.library(*lands("Plains", 3))
        bob.library(*lands("Plains", 3))
        carol.library(*lands("Plains", 3))
        alice.activates(loric)
        allPass()
        alice.casts(mustering)
        resolveAll()
        expect { "Soldier Token".power shouldBe 1; "Soldier Token" lacksKeyword Keyword.Lifelink.kind }
        for (turn in 2..3) {
            advanceTo(TurnStep.PrecombatMain, turn = turn)
            expect { recruit.power shouldBe 3; recruit.toughness shouldBe 2; recruit hasKeyword Keyword.Lifelink.kind }
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { recruit.power shouldBe 2; recruit lacksKeyword Keyword.Lifelink.kind }
    }

    // CR 114.2, 503.1a: at each opponent's upkeep that player chooses and sacrifices, never the emblem's owner
    @Test
    fun loricsEmblemMakesEachOpponentSacrifice() = scenario(players = 3) {
        alice.battlefield(loric, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield(orsa)
        alice.library(*lands("Plains", 3))
        bob.battlefield(golem, falconer)
        bob.library(*lands("Plains", 3))
        carol.battlefield(captain)
        carol.library(*lands("Plains", 3))
        alice.activates(loric, ability = 2)
        allPass()
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut()
        assertEquals(bob.id, pending?.player)
        bob.chooses(golem)
        playOut()
        expect { golem.zone shouldBe Zone.Exile; falconer.zone shouldBe Zone.Battlefield; captain.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { captain.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { orsa.zone shouldBe Zone.Battlefield }
    }
}
