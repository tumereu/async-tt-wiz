package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The DOM cards of chunk 05 that give the engine something new, played: the invented names carry the oracle text of Fall of the Thran,
 * Garna, the Bloodflame, Shanna, Sisay's Legacy, Bloodstone Goblin, Hallar, the Firefletcher, Torgaar, Famine Incarnate (its enters trigger),
 * Dauntless Bodyguard, Corrosive Ooze and Firesong and Sunspeaker.
 */
class DomChunk05ReturnsAndTriggersScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val unmaking = Cards.invent("The Thran Unmaking", "{5}{W}", "Enchantment — Saga", """
        $sagaReminder
        I — Destroy all lands.
        II, III — Each player returns two land cards from their graveyard to the battlefield.
    """)
    private val kesh = Cards.invent("Kesh, the Pyre Warden", "{B}{R}", "Legendary Creature — Human Warrior", """
        Flash
        When Kesh enters, return to your hand all creature cards in your graveyard that were put there from anywhere this turn.
        Other creatures you control have haste.
    """, "3/3")
    private val ilsa = Cards.invent("Ilsa, Mira's Ward", "{G}{W}", "Legendary Creature — Human Warrior", """
        Ilsa can't be the target of abilities your opponents control.
        Ilsa gets +1/+1 for each creature you control.
    """, "0/0")
    private val brawler = Cards.invent("Kickstone Brawler", "{1}{R}", "Creature — Goblin Warrior",
        "Whenever you cast a spell, if that spell was kicked, this creature gets +1/+1 and gains menace until end of turn. (It can't be blocked except by two or more creatures.)", "2/2")
    private val toral = Cards.invent("Toral, the Flamebow", "{1}{R}{G}", "Legendary Creature — Elf Archer", """
        Trample
        Whenever you cast a spell, if that spell was kicked, put a +1/+1 counter on Toral, then Toral deals damage equal to the number of +1/+1 counters on it to each opponent.
    """, "3/3")
    private val vorga = Cards.invent("Vorga, Famine Avatar", "{B}{B}", "Legendary Creature — Avatar",
        "When Vorga enters, up to one target player's life total becomes half their starting life total, rounded down.", "7/6")
    private val shieldbearer = Cards.invent("Vigilant Shieldbearer", "{W}", "Creature — Human Knight", """
        As this creature enters, choose another creature you control.
        Sacrifice this creature: The chosen creature gains indestructible until end of turn.
    """, "2/1")
    private val ooze = Cards.invent("Gearrot Ooze", "{1}{G}", "Creature — Ooze",
        "Whenever this creature blocks or becomes blocked by an equipped creature, destroy all Equipment attached to that creature at end of combat.", "2/2")
    private val sunpyre = Cards.invent("Sunpyre and Dawnsinger", "{R}{W}", "Legendary Creature — Minotaur Cleric", """
        Red instant and sorcery spells you control have lifelink.
        Whenever a white instant or sorcery spell causes you to gain life, Sunpyre and Dawnsinger deals 3 damage to target creature or player.
    """, "4/6")

    private val tonic = Cards.invent("Kindled Tonic", "{R}", "Instant", """
        Kicker {1}
        You gain 1 life.
    """)
    private val draught = Cards.invent("Sunlit Draught", "{W}", "Instant", """
        Kicker {1}
        You gain 2 life.
    """)
    private val lash = Cards.invent("Searing Lash", "{R}", "Instant", "Searing Lash deals 1 damage to any target.")
    private val helix = Cards.invent("Dawnflare Helix", "{R}{W}", "Instant", "Dawnflare Helix deals 2 damage to any target.")
    private val unspooling = Cards.invent("Silt Unspooling", "{U}", "Instant", "Mill two cards.")
    private val writ = Cards.invent("Writ of Ending", "{B}", "Instant", "Destroy target creature.")
    private val blade = Cards.invent("Plain Bronze Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val adept = Cards.invent("Emberwick Adept", "{R}", "Creature — Human Shaman", "{T}: Emberwick Adept deals 1 damage to any target.", "1/1")
    private val brannoc = Cards.invent("Brannoc, Dawn Herald", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val elk = Cards.invent("Hollowbark Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val raider = Cards.invent("Ashfang Raider", "{2}{R}", "Creature — Human Warrior", "", "2/3")
    private val vole = Cards.invent("Fernlit Vole", "{G}", "Creature — Rat", "", "1/1")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 101.4, 608.2d: each player chooses two land cards from their own graveyard in turn order, all of them when fewer (CR 609.3); CR 608.2f:
    // they return at once, each under the control of the player who returned it
    @Test
    fun unmakingReturnsTwoLandsOfEachPlayersChoice() = scenario(players = 3) {
        alice.graveyard("Plains", "Island", "Swamp")
        bob.graveyard("Mountain", elk)
        carol.graveyard("Forest", "Island")
        loreChapter(unmaking, 2)
        playOut("Plains", "Swamp", "Forest", "Island")
        expect {
            alice.battlefield has "Plains"
            alice.battlefield has "Swamp"
            alice.graveyard has "Island"
            bob.battlefield has "Mountain"
            bob.graveyard has elk
            carol.battlefield has "Forest"
            carol.battlefield has "Island"
        }
    }

    // CR 400.7: the creature cards put into Alice's graveyard this turn, from the battlefield or from her library, come back to her hand; the one
    // there since before this turn and the land card stay
    @Test
    fun keshReturnsTheCreatureCardsPutIntoTheGraveyardThisTurn() = scenario {
        alice.battlefield(vole, "Mountain", "Mountain", "Island", "Swamp")
        alice.graveyard(elk)
        alice.library(raider, "Plains", "Plains")
        alice.hand(lash, unspooling, kesh)
        alice.casts(lash, target = vole)
        resolveAll()
        alice.casts(unspooling)
        resolveAll()
        alice.casts(kesh)
        resolveAll()
        expect {
            alice.hand has vole
            alice.hand has raider
            alice.graveyard has elk
            alice.graveyard has "Plains"
            alice.battlefield has kesh
        }
    }

    // CR 115.1, 113.8: Bob's activated ability can't target Ilsa, though it can target Alice's other creature and Alice; Carol's spell can target
    // Ilsa; CR 613.4c: +1/+1 for each creature Alice controls, Ilsa included
    @Test
    fun ilsaCantBeTargetedByAnOpponentsAbilityButCanBeBySpells() = scenario(players = 3) {
        alice.battlefield(ilsa, elk)
        bob.battlefield(adept)
        carol.battlefield("Mountain")
        carol.hand(lash)
        turn(number = 2, active = bob)
        expect {
            ilsa.power shouldBe 2
            ilsa.toughness shouldBe 2
        }
        bob.activates(adept)
        val byAbility = decision<Decision.Targets>().options
        assertFalse(target(ilsa) in byAbility)
        assertTrue(target(elk) in byAbility && target("alice") in byAbility)
        answer(Answer.Targets(listOf(target("alice"))))
        resolveAll()
        bob.passes()
        carol.casts(lash)
        assertTrue(target(ilsa) in decision<Decision.Targets>().options)
    }

    // CR 603.4, 702.33d: a kicked spell triggers both (that spell's kicker, not theirs); CR 608.2c: Toral counts the counter it just got and each
    // opponent is dealt that much; a spell cast without its kicker triggers neither
    @Test
    fun aKickedSpellPumpsTheBrawlerAndToralHitsEachOpponent() = scenario(players = 3) {
        alice.battlefield(brawler, "Mountain", "Mountain", "Plains")
        alice.battlefield(toral, counters = listOf(p1p1 to 1))
        alice.hand(tonic, draught)
        alice.casts(tonic, kicked = 1, paying = listOf("Mountain", "Mountain#1"))
        resolveAll()
        expect {
            brawler.power shouldBe 3
            brawler.toughness shouldBe 3
            brawler hasKeyword Keyword.Menace.kind
            toral.counters(p1p1) shouldBe 2
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 21
        }
        alice.casts(draught, kicked = 0)
        expect { state.stack.size shouldBe 1 }
        resolveAll()
        expect {
            alice.life shouldBe 23
            brawler.power shouldBe 3
            toral.counters(p1p1) shouldBe 2
            bob.life shouldBe 18
        }
    }

    // CR 119.5, 103.4: Carol's life total becomes 10, half her starting 20 (she gains 7); CR 115.1: up to one target player, the others keep theirs
    @Test
    fun vorgaSetsTheTargetPlayersLifeToHalfTheirStartingLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(vorga)
        carol.life = 3
        alice.casts(vorga)
        resolveAll()
        targets("carol")
        resolveAll()
        expect {
            carol.life shouldBe 10
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 607.2d: the creature chosen as the Shieldbearer entered gains indestructible after the cost sacrificed the Shieldbearer (the choice read
    // from its last known information, CR 113.7a); CR 702.12b: the destroy spell leaves it; the creature not chosen gains nothing
    @Test
    fun theSacrificedShieldbearerMakesTheChosenCreatureIndestructible() = scenario {
        alice.battlefield(elk, vole, "Plains", "Swamp")
        alice.hand(shieldbearer, writ)
        alice.casts(shieldbearer)
        resolveAll()
        alice.chooses(elk)
        resolveAll()
        alice.activates(shieldbearer)
        resolveAll()
        expect {
            alice.graveyard has shieldbearer
            elk hasKeyword Keyword.Indestructible.kind
            vole lacksKeyword Keyword.Indestructible.kind
        }
        alice.casts(writ, target = elk)
        resolveAll()
        expect { alice.battlefield has elk }
    }

    // CR 509.3c: blocking an equipped attacker triggers; CR 603.7c: at end of combat the Equipment attached to it is destroyed, though the Ooze
    // died in the combat; the attacker survives
    @Test
    fun theOozeBlockingAnEquippedAttackerDestroysItsEquipmentAtEndOfCombat() = scenario {
        alice.battlefield(ooze)
        bob.battlefield(raider, blade)
        attach(blade, raider)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(raider, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(ooze to raider)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect {
            bob.graveyard has blade
            bob.battlefield has raider
            alice.graveyard has ooze
        }
    }

    // CR 119.9: Alice's white instant makes her gain life: 3 damage to the target; CR 115.4: a creature or player, no planeswalker; CR 702.15b:
    // a red instant has lifelink, but the life its damage gains her isn't a white spell's; a red and white instant's lifelink gain is
    @Test
    fun sunpyreDealsThreeWhenAWhiteSpellMakesItsControllerGainLife() = scenario {
        alice.battlefield(sunpyre, "Plains", "Plains", "Mountain", "Mountain")
        alice.hand(draught, lash, helix)
        bob.battlefield(elk)
        bob.battlefield(brannoc, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(draught, kicked = 0)
        resolveAll()
        val options = decision<Decision.Targets>().options
        assertTrue(target(elk) in options && target("bob") in options)
        assertFalse(target(brannoc) in options)
        targets("bob")
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 17
        }
        alice.casts(lash, target = elk)
        resolveAll()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 17
            state.stack.size shouldBe 0
        }
        alice.casts(helix, target = "bob")
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 12
        }
    }
}
