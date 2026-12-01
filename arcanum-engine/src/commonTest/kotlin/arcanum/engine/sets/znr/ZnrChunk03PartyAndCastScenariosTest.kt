package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The ZNR party, kicked-spell and free-cast cards of chunk 03, played: the invented names carry the oracle text of Base Camp, Coveted Prize,
 * Roiling Vortex, Sea Gate Colossus, Throne of Makindi, Thwart the Grave, Vine Gecko and Zagras, Thief of Heartbeats.
 */
class ZnrChunk03PartyAndCastScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"

    private val camp = Cards.invent("Outfitters' Camp", null, "Land", """
        This land enters tapped.
        {T}: Add {C}.
        {T}: Add one mana of any color. Spend this mana only to cast a Cleric, Rogue, Warrior, or Wizard spell or to activate an ability of a Cleric, Rogue, Warrior, or Wizard.
    """)
    private val prize = Cards.invent("Hoard of the Depths", "{4}{B}", "Sorcery", """
        This spell costs {1} less to cast for each creature in your party. $partyReminder
        Search your library for a card, put it into your hand, then shuffle. If you have a full party, you may cast a spell with mana value 4 or less from your hand without paying its mana cost.
    """)
    private val vortex = Cards.invent("Churning Cyclone", "{1}{R}", "Enchantment", """
        At the beginning of each player's upkeep, this enchantment deals 1 damage to them.
        Whenever a player casts a spell, if no mana was spent to cast that spell, this enchantment deals 5 damage to that player.
        {R}: Your opponents can't gain life this turn.
    """)
    private val colossus = Cards.invent("Harbor Golem", "{7}", "Artifact Creature — Golem Warrior", """
        This spell costs {1} less to cast for each creature in your party. $partyReminder
    """, "7/5")
    private val throne = Cards.invent("Seat of Embellishment", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Put a charge counter on this land.
        {T}, Remove a charge counter from this land: Add two mana of any one color. Spend this mana only to cast kicked spells.
    """)
    private val thwart = Cards.invent("Reclaim the Fallen", "{4}{B}{B}", "Sorcery", """
        This spell costs {1} less to cast for each creature in your party. $partyReminder
        Return target creature card and up to one target Cleric, Rogue, Warrior, or Wizard creature card from your graveyard to the battlefield.
    """)
    private val gecko = Cards.invent("Trellis Gecko", "{1}{G}", "Creature — Elemental Lizard", """
        The first kicked spell you cast each turn costs {1} less to cast.
        Whenever you cast a kicked spell, put a +1/+1 counter on this creature.
    """, "2/2")
    private val zagras = Cards.invent("Vossa, Heart Thief", "{4}{B}{R}", "Legendary Creature — Vampire Rogue", """
        This spell costs {1} less to cast for each creature in your party.
        Flying, deathtouch, haste
        Other creatures you control have deathtouch.
        Whenever a creature you control deals combat damage to a planeswalker, destroy that planeswalker.
    """, "4/4")

    private val clericWizard = Cards.invent("Tidecall Mystic", "{1}{U}", "Creature — Merfolk Cleric Wizard", "", "1/2")
    private val wizard = Cards.invent("Tidecall Scholar", "{U}", "Creature — Merfolk Wizard", "", "1/1")
    private val rogue = Cards.invent("Tidecall Cutpurse", "{1}{B}", "Creature — Human Rogue", "", "2/1")
    private val warrior = Cards.invent("Tidecall Brawler", "{1}{R}", "Creature — Kor Warrior", "", "2/2")
    private val cleric = Cards.invent("Tidecall Acolyte", "{W}", "Creature — Kor Cleric", "", "1/1")
    private val adept = Cards.invent("Tidecall Adept", "{1}{U}", "Creature — Human Wizard", "{U}: Tidecall Adept gets +1/+0 until end of turn.", "1/1")
    private val hound = Cards.invent("Tidecall Hound", "{G}", "Creature — Dog", "{G}: Tidecall Hound gets +1/+0 until end of turn.", "1/1")
    private val ogre = Cards.invent("Tidecall Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val surge = Cards.invent("Trellis Surge", "{G}", "Instant", """
        Kicker {2} (You may pay an additional {2} as you cast this spell.)
        Put a +1/+1 counter on target creature.
    """)
    private val trinket = Cards.invent("Tidecall Trinket", "{0}", "Artifact", "")
    private val charm = Cards.invent("Tidecall Charm", "{1}", "Artifact", "")
    private val walker = Cards.invent("Tidecall Seer", "{3}{U}", "Legendary Planeswalker — Tidecall", "[+1]: Draw a card.", loyalty = "5")

    // CR 700.8a-b: a Cleric Wizard, a Wizard and a Rogue are a party of three (the Cleric Wizard counted as the Cleric); an opponent's Warrior
    // isn't in it, so the {7} spell costs {4}: three lands can't pay, four can (CR 601.2f)
    @Test
    fun colossusCountsTheBestPartyOfItsController() = scenario(players = 3) {
        alice.battlefield(clericWizard, wizard, rogue, "Island", "Island", "Island")
        bob.battlefield(warrior)
        alice.hand(colossus)
        alice.casts(colossus)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    @Test
    fun colossusForFourWithAPartyOfThree() = scenario(players = 3) {
        alice.battlefield(clericWizard, wizard, rogue, "Island", "Island", "Island", "Island")
        bob.battlefield(warrior)
        alice.hand(colossus)
        alice.casts(colossus)
        resolveAll()
        expect { alice.battlefield has colossus }
    }

    // CR 700.8c, 608.2g, 118.9: a full party makes it cost {B}; the searched card goes to the hand, then a spell of mana value 4 or less is cast
    // from the hand without paying its mana cost
    @Test
    fun prizeWithAFullPartyCastsAFreeSpell() = scenario {
        alice.battlefield(cleric, rogue, warrior, wizard, "Swamp")
        alice.hand(prize)
        alice.library(ogre, "Island", "Island")
        alice.casts(prize)
        resolveAll()
        alice.chooses(ogre)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(ogre)
        resolveAll()
        expect {
            alice.battlefield has ogre
            alice.graveyard has prize
        }
    }

    // CR 106.6, 602.1: the camp's coloured mana pays for a Wizard spell and a Wizard's ability, not for a Dog spell or a Dog's ability
    @Test
    fun campManaOnlyForThePartyTypes() = scenario {
        alice.battlefield(camp, adept, hound)
        alice.hand(wizard)
        val castable = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Cast>().map { it.card }
        assertTrue(card(wizard) in castable, "a Wizard spell: $castable")
        alice.activates(adept)
        resolveAll()
        expect { adept.power shouldBe 2 }
    }

    @Test
    fun campManaNotForOtherCreatures() = scenario {
        alice.battlefield(camp, adept)
        alice.hand(hound)
        val castable = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Cast>().map { it.card }
        assertTrue(card(hound) !in castable, "a Dog spell: $castable")
    }

    @Test
    fun campManaNotForOtherCreaturesAbilities() = scenario {
        alice.battlefield(camp, hound)
        alice.activates(hound)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 603.4, 601.2h: a spell cast with no mana spent deals 5 to its caster (with three players, the one who cast it); one paid for doesn't
    @Test
    fun vortexPunishesAFreeSpell() = scenario(players = 3) {
        turn(number = 1, active = carol)
        alice.battlefield(vortex)
        carol.battlefield("Plains")
        carol.hand(trinket, charm)
        carol.casts(trinket)
        resolveAll()
        carol.casts(charm)
        resolveAll()
        expect {
            carol.battlefield has trinket
            carol.battlefield has charm
            carol.life shouldBe 15
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 106.6, 702.33d: the throne's two mana pay for a kicked spell
    @Test
    fun throneManaPaysForAKickedSpell() = scenario {
        alice.battlefield(throne, counters = listOf(charge to 1))
        alice.battlefield("Forest", ogre)
        alice.hand(surge)
        alice.casts(surge, target = ogre, kicked = 1)
        resolveAll()
        expect {
            alice.graveyard has surge
            ogre.counters(p1p1) shouldBe 1
            throne.counters(charge) shouldBe 0
        }
    }

    // CR 106.6: unkicked, the throne's two mana can't pay for it (and its {C} doesn't pay {G})
    @Test
    fun throneManaNotForAnUnkickedSpell() = scenario {
        alice.battlefield(throne, counters = listOf(charge to 1))
        alice.battlefield(ogre)
        alice.hand(surge)
        alice.casts(surge, target = ogre, kicked = 0)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 115.3, 400.7: both targets return to the battlefield
    @Test
    fun thwartReturnsBothTargets() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(ogre, wizard)
        alice.hand(thwart)
        alice.casts(thwart, targets = listOf(ogre, wizard))
        resolveAll()
        expect {
            alice.battlefield has ogre
            alice.battlefield has wizard
        }
    }

    // CR 601.2f, 702.33d: an unkicked spell doesn't count, so the next kicked one costs {1} less: three lands pay for both; each kicked spell
    // triggers
    @Test
    fun geckoReducesTheFirstKickedSpell() = scenario {
        alice.battlefield(gecko, "Forest", "Forest", "Forest")
        alice.hand(surge, surge)
        alice.casts(surge, target = gecko, kicked = 0)
        resolveAll()
        alice.casts(surge, target = gecko, kicked = 1)
        resolveAll()
        expect {
            gecko.counters(p1p1) shouldBe 3
            alice.hand.size shouldBe 0
        }
    }

    // CR 601.2f: the second kicked spell of the turn costs its full {2}{G}: two lands left can't pay
    @Test
    fun geckoDoesntReduceTheSecondKickedSpell() = scenario {
        alice.battlefield(gecko, "Forest", "Forest", "Forest", "Forest")
        alice.hand(surge, surge)
        alice.casts(surge, target = gecko, kicked = 1)
        resolveAll()
        alice.casts(surge, target = gecko, kicked = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 120.3, 701.8a: a creature (with deathtouch, which doesn't matter to a planeswalker, CR 702.2b) deals combat damage to a planeswalker,
    // which loses loyalty and then is destroyed
    @Test
    fun zagrasDestroysADamagedPlaneswalker() = scenario {
        alice.battlefield(zagras, rogue)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rogue, defender = walker)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { bob.graveyard has walker }
    }
}
