package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Re-audit fixes, lane 2 batch 05 (push 2026-12-22), played: supported cards a re-audit flagged, each checked against its oracle text and
 * the Comprehensive Rules. A misread's scenario fails before its fix; a false alarm's shows the engine right. The cards are invented, with
 * the real cards' oracle text.
 */
class Reaudit2Fixes05ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val doom = Cards.invent("Sudden Doom R05", "{B}", "Instant", "Destroy target creature.")
    private val brute = Cards.invent("Moss Brute R05", "{2}{G}", "Creature — Beast", "", "3/3")
    private val sprite = Cards.invent("Reed Sprite R05", "{G}", "Creature — Faerie", "", "1/1")
    private val titan = Cards.invent("Crag Titan R05", "{4}{G}", "Creature — Giant", "", "5/5")
    private val hound = Cards.invent("Shale Hound R05", "{1}{G}", "Creature — Dog", "", "2/2")

    // ---- Horrid Shadowspinner

    private val spinner = Cards.invent("Webdark Spinner R05", "{1}{U}{B}", "Creature — Horror", """
        Lifelink
        Whenever this creature attacks, you may draw cards equal to its power. If you do, discard that many cards.
    """, "2/3")
    private val mantle = Cards.invent("Hoarder's Mantle R05", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+0 for each card in your hand.
    """)

    // Horrid Shadowspinner: "that many" is the number of cards the draw was told to draw, its power as the draw determined it (3), not its
    // power read again once the drawn cards made it 6 (CR 608.2h, 121.2): Alice keeps one card
    @Test
    fun discardsAsManyAsItWasToldToDraw() = scenario {
        alice.battlefield(spinner, mantle)
        attach(mantle, spinner)
        alice.hand("Island")
        alice.library("Island", "Island", "Island", "Island")
        expect { spinner.power shouldBe 3 }
        unblocked(spinner, picks = listOf("Island", "Island", "Island"))
        expect {
            alice.hand.size shouldBe 1
            alice.graveyard.size shouldBe 3
        }
    }

    // ---- Infernal Vessel

    private val vessel = Cards.invent("Pitborn Vessel R05", "{2}{B}", "Creature — Human Cleric",
        "When this creature dies, if it wasn't a Demon, return it to the battlefield under its owner's control with two +1/+1 counters on it. " +
            "It's a Demon in addition to its other types.", "2/1")
    private val herald = Cards.invent("Pit Herald R05", "{1}{B}", "Creature — Demon",
        "Whenever a Demon you control enters, each opponent loses 1 life and you gain 1 life.", "1/1")

    // Infernal Vessel: "It's a Demon in addition to its other types" of the ability that returns it applies as it enters, not after
    // (CR 611.2e): it enters as a Demon, so a Demon-enters trigger triggers
    @Test
    fun returnsAsADemon() = scenario(players = 3) {
        alice.battlefield("Swamp", vessel, herald)
        alice.hand(doom)
        alice.casts(doom, target = vessel)
        resolveAll()
        expect {
            alice.battlefield has vessel
            vessel.subtypes.map { it.name } shouldBe listOf("Human", "Cleric", "Demon")
            vessel.counters(p1p1) shouldBe 2
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // ---- Kaito, Bane of Nightmares

    private val kaizen = Cards.invent("Kaizen, Bane of Dreams R05", "{2}{U}{B}", "Legendary Planeswalker — Kaito", """
        Ninjutsu {1}{U}{B} ({1}{U}{B}, Return an unblocked attacker you control to hand: Put this card onto the battlefield from your hand tapped and attacking.)
        During your turn, as long as Kaizen has one or more loyalty counters on him, he's a 3/4 Ninja creature and has hexproof.
        [+1]: You get an emblem with "Ninjas you control get +1/+1."
        [0]: Surveil 2. Then draw a card for each opponent who lost life this turn.
        [−2]: Tap target creature. Put two stun counters on it.
    """, loyalty = "4")
    private val jolt = Cards.invent("Sparkjolt R05", "{R}", "Instant", "Sparkjolt R05 deals 2 damage to target creature.")

    // Kaito: "he's a 3/4 Ninja creature" sets his card type and creature type (no "still a planeswalker"): during his controller's turn he is
    // a legendary Ninja creature, not a planeswalker nor a Kaito (CR 205.1a, 205.1b), so damage dealt to him is marked and removes no loyalty
    // counters (CR 120.3c, 120.3e); his loyalty abilities can still be activated (CR 606.3)
    @Test
    fun aNinjaCreatureNotAPlaneswalkerDuringYourTurn() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.battlefield(kaizen, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(jolt)
        expect {
            kaizen.types shouldBe listOf(CardType.Creature)
            kaizen.subtypes.map { it.name } shouldBe listOf("Ninja")
        }
        alice.casts(jolt, target = kaizen)
        resolveAll()
        expect {
            alice.battlefield has kaizen
            kaizen.counters(CounterKind.Loyalty) shouldBe 4
        }
        alice.activates(kaizen, ability = 1)
        resolveAll()
        expect { kaizen.counters(CounterKind.Loyalty) shouldBe 5 }
    }

    // ---- Kraven the Hunter

    private val kroven = Cards.invent("Kroven the Stalker R05", "{1}{B}{G}", "Legendary Creature — Human Warrior Villain", """
        Trample
        Whenever a creature an opponent controls with the greatest power among creatures that player controls dies, draw a card and put a +1/+1 counter on Kroven the Stalker R05.
    """, "4/3")

    // Kraven the Hunter: "creatures that player controls" are the dying creature's controller's: Bob's 3/3 is the greatest among his
    // creatures though Carol's 5/5 is greater, so it triggers; his 1/1 doesn't
    @Test
    fun theGreatestAmongItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", kroven)
        alice.hand(doom, doom)
        alice.library("Island", "Island")
        bob.battlefield(brute, sprite)
        carol.battlefield(titan)
        alice.casts(doom, target = sprite)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            kroven.counters(p1p1) shouldBe 0
        }
        alice.casts(doom, target = brute)
        resolveAll()
        expect {
            bob.graveyard has brute
            alice.hand.size shouldBe 1
            kroven.counters(p1p1) shouldBe 1
        }
    }

    private val ruin = Cards.invent("Wind of Ruin R05", "{4}{B}{B}", "Sorcery", "Destroy all creatures you don't control.")

    // Kraven the Hunter: a leaves-the-battlefield trigger looks back at the objects as they were just before the event (CR 603.10a): the
    // creatures dying with Bob's 1/1 were still his then, so his 3/3 was the greatest of his; his 3/3 and Carol's 5/5 trigger, his 1/1 doesn't
    @Test
    fun lookedBackAtTheBoardBeforeTheyAllDied() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", kroven)
        alice.hand(ruin)
        alice.library("Island", "Island", "Island")
        bob.battlefield(brute, sprite)
        carol.battlefield(titan)
        alice.casts(ruin)
        resolveAll()
        expect {
            bob.graveyard has brute
            bob.graveyard has sprite
            carol.graveyard has titan
            alice.hand.size shouldBe 2
            kroven.counters(p1p1) shouldBe 2
        }
    }

    // ---- Imprisoned in the Moon (false alarm)

    private val prison = Cards.invent("Moonbound Prison R05", "{2}{U}", "Enchantment — Aura", """
        Enchant creature, land, or planeswalker
        Enchanted permanent is a colorless land with "{T}: Add {C}" and loses all other card types and abilities.
    """)
    private val hollow = Cards.invent("Dryad Hollow R05", null, "Land Creature — Forest Dryad", "", "1/1")

    // Imprisoned in the Moon: it sets the card type to land only; the subtypes of the types it loses go with them, but a land type stays, land
    // still being its card type (CR 205.1a): a Forest Dryad land creature becomes a colorless Forest land whose only ability is "{T}: Add {C}"
    // (the Forest's own mana ability is lost with the others, CR 305.6, 613.1f)
    @Test
    fun aLandKeepsItsLandType() = scenario {
        alice.battlefield(hollow, prison)
        attach(prison, hollow)
        expect {
            hollow.types shouldBe listOf(CardType.Land)
            hollow.subtypes shouldBe listOf(Subtype("Forest"))
            hollow.colors shouldBe emptyList()
            hollow.view.characteristics!!.abilities.map { (it.ability as? Ability.Activated)?.text } shouldBe listOf("{T}: Add {C}.")
        }
    }

    // ---- Leyline of Transformation

    private val leyline = Cards.invent("Leyline of Changing R05", "{2}{U}{U}", "Enchantment", """
        If this card is in your opening hand, you may begin the game with it on the battlefield.
        As this enchantment enters, choose a creature type.
        Creatures you control are the chosen type in addition to their other types. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
    """)
    private val pilferer = Cards.invent("Night Pilferer R05", "{3}{B}{B}", "Legendary Creature — Human Rogue Villain",
        "When Night Pilferer R05 enters, look at the top nine cards of target opponent's library, exile two of them face down, then put the rest on " +
            "the bottom of their library in a random order. You may play the exiled cards for as long as they remain exiled. Mana of any type can be " +
            "spent to cast spells this way.", "2/3")

    // Leyline of Transformation: Bob's creature card that Alice casts is a creature card he owns that isn't on the battlefield, a spell being
    // a card on the stack (CR 112.1): the chosen type while Alice's spell; once on the battlefield under her control, no longer
    @Test
    fun aCardYouOwnOnTheStackAsAnotherPlayersSpell() = scenario(players = 3) {
        bob.hand(leyline)
        bob.library(hound, "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.battlefield("Swamp", "Swamp")
        alice.hand(pilferer)
        bob.castsWithoutCosts(leyline)
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        alice.castsWithoutCosts(pilferer)
        playOut("bob", hound, "Island")
        expect { bob.exile has hound }
        alice.casts(hound, paying = listOf("Swamp", "Swamp"))
        expect { assertTrue(hound.subtypes.contains(Subtype("Elf")), "${hound.subtypes}") }
        resolveAll()
        expect {
            alice.battlefield has hound
            assertEquals(listOf(Subtype("Dog")), hound.subtypes)
        }
    }

    // ---- Deadly Brew (left in batch 03; reads right since REAUDIT batch 02's fix)

    private val concoction = Cards.invent("Toxic Concoction R05", "{B}{G}", "Sorcery",
        "Each player sacrifices a creature or planeswalker of their choice. If you sacrificed a permanent this way, you may return another " +
            "permanent card from your graveyard to your hand.")

    // Deadly Brew: every player chooses in turn order, then all sacrifice at once (CR 101.4); Alice sacrificed one, so she may return another
    // permanent card from her graveyard, not the one she sacrificed (CR 400.7, 608.2c)
    @Test
    fun eachPlayerSacrificesThenYouReturnAnother() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", sprite)
        alice.hand(concoction)
        alice.graveyard(brute)
        bob.battlefield(titan)
        carol.battlefield(hound)
        alice.casts(concoction)
        playOut(sprite, titan, hound, brute)
        expect {
            alice.hand has brute
            alice.graveyard has sprite
            bob.graveyard has titan
            carol.graveyard has hound
        }
    }
}
