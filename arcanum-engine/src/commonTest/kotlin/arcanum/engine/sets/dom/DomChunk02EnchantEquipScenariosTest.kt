package arcanum.engine.sets.dom

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Expectations
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The DOM Aura and Equipment cards of chunk 02 that give the engine something new, played: the invented names carry the oracle text of
 * Deep Freeze, Curator's Ward, On Serra's Wings, Demonic Vigor, In Bolas's Clutches, Helm of the Host, Shield of the Realm, Blackblade
 * Reforged, Forebear's Blade and Sorcerer's Wand.
 */
class DomChunk02EnchantEquipScenariosTest {
    private val shackle = Cards.invent("Glacial Shackle", "{2}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has base power and toughness 0/4, has defender, loses all other abilities, and is a blue Wall in addition to its other colors and types.
    """)
    private val veil = Cards.invent("Keeper's Veil", "{2}{U}", "Enchantment — Aura", """
        Enchant permanent
        Enchanted permanent has hexproof.
        When enchanted permanent leaves the battlefield, if it was historic, draw two cards. (Artifacts, legendaries, and Sagas are historic.)
    """)
    private val pinions = Cards.invent("On Seraphic Pinions", "{3}{W}", "Legendary Enchantment — Aura", """
        Enchant creature
        Enchanted creature is legendary, gets +1/+1, and has flying, vigilance, and lifelink.
    """)
    private val persistence = Cards.invent("Grim Persistence", "{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
        When enchanted creature dies, return that card to its owner's hand.
    """)
    private val grip = Cards.invent("In the Tyrant's Grip", "{4}{U}{U}", "Legendary Enchantment — Aura", """
        Enchant permanent
        You control enchanted permanent.
        Enchanted permanent is legendary.
    """)
    private val crown = Cards.invent("Crown of the Legion", "{4}", "Legendary Artifact — Equipment", """
        At the beginning of combat on your turn, create a token that's a copy of equipped creature, except the token isn't legendary. That token gains haste.
        Equip {5}
    """)
    private val buckler = Cards.invent("Buckler of the Crown", "{2}", "Artifact — Equipment", """
        If a source would deal damage to equipped creature, prevent 2 of that damage.
        Equip {1}
    """)
    private val heirblade = Cards.invent("Heirblade Remade", "{2}", "Legendary Artifact — Equipment", """
        Equipped creature gets +1/+1 for each land you control.
        Equip legendary creature {3}
        Equip {7}
    """)
    private val edge = Cards.invent("Ancestor's Edge", "{3}", "Artifact — Equipment", """
        Equipped creature gets +3/+0 and has vigilance and trample.
        Whenever equipped creature dies, attach this Equipment to target creature you control.
        Equip {3}
    """)
    private val rod = Cards.invent("Conjurer's Rod", "{1}", "Artifact — Equipment", """
        Equipped creature has "{T}: This creature deals 1 damage to target player or planeswalker. If this creature is a Wizard, it deals 2 damage instead."
        Equip {3}
    """)
    private val drake = Cards.invent("Cinder Drake", "{2}{R}", "Creature — Drake", "Flying", "3/3")
    private val aurochs = Cards.invent("Meadow Aurochs", "{1}{G}", "Creature — Aurochs", "", "2/2")
    private val squire = Cards.invent("Bannerhill Squire", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val captain = Cards.invent("Varn, Banner Captain", "{2}{W}", "Legendary Creature — Human Knight", "", "2/2")
    private val adept = Cards.invent("Tower Adept", "{1}{U}", "Creature — Human Wizard", "", "1/1")
    private val doom = Cards.invent("Doom Decree", "{1}{B}", "Instant", "Destroy target creature.")
    private val anvil = Cards.invent("Brass Anvil", "{2}", "Artifact")

    private fun Expectations.legendary(card: CardRef) = Supertype.Legendary in card.view.characteristics!!.supertypes

    // CR 613.1f, 613.7: one effect: its other abilities are lost before defender is gained, so it keeps defender and loses flying; CR 613.4b:
    // base 0/4; CR 205.1b, 613.1d-e: blue and a Wall in addition to its other colors and types
    @Test
    fun deepFreezeLeavesOnlyDefender() = scenario {
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield(drake)
        alice.hand(shackle)
        alice.casts(shackle, target = drake)
        resolveAll()
        expect {
            drake.power shouldBe 0
            drake.toughness shouldBe 4
            drake hasKeyword Keyword.Defender.kind
            drake lacksKeyword Keyword.Flying.kind
            drake.colors.toSet() shouldBe setOf(Color.Red, Color.Blue)
            drake.types shouldBe listOf(CardType.Creature)
            drake.subtypes.toSet() shouldBe setOf(Subtype("Drake"), Subtype("Wall"))
        }
    }

    // CR 603.10a, 603.4, 700.6: the creature was legendary just before it died (another Aura's effect, CR 205.4a), so it was historic; the Ward's
    // controller draws two (CR 303.4e), its hexproof no bar to the creature's own controller (CR 702.11b)
    @Test
    fun curatorsWardDrawsForACreatureMadeLegendary() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", aurochs, pinions)
        attach(pinions, aurochs)
        bob.battlefield(veil)
        attach(veil, aurochs)
        bob.library("Island", "Island", "Island")
        alice.hand(doom)
        expect {
            aurochs.power shouldBe 3
            aurochs hasKeyword Keyword.Lifelink.kind
            aurochs hasKeyword Keyword.Hexproof.kind
            assertTrue(legendary(card(aurochs)))
        }
        alice.casts(doom, target = aurochs)
        resolveAll()
        expect {
            aurochs.zone shouldBe Zone.Graveyard
            bob.hand.size shouldBe 2
            alice.hand.size shouldBe 0
        }
    }

    // CR 603.4, 700.6: a creature that wasn't historic as it left draws nothing
    @Test
    fun curatorsWardDrawsNothingForANonhistoricCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", aurochs, veil)
        attach(veil, aurochs)
        alice.library("Island", "Island", "Island")
        alice.hand(doom)
        alice.casts(doom, target = aurochs)
        resolveAll()
        expect {
            aurochs.zone shouldBe Zone.Graveyard
            alice.graveyard has veil
            alice.hand.size shouldBe 0
        }
    }

    // CR 603.10a, 400.7, 108.3: "that card" is the dead creature's card, returned to its owner's hand, not the Aura controller's
    @Test
    fun demonicVigorReturnsTheCardToItsOwner() = scenario(players = 3) {
        bob.battlefield(squire)
        alice.battlefield("Swamp", "Swamp", persistence)
        attach(persistence, squire)
        alice.hand(doom)
        expect { squire.power shouldBe 3 }
        alice.casts(doom, target = squire)
        resolveAll()
        expect {
            bob.hand has squire
            alice.hand.size shouldBe 0
            alice.graveyard has persistence
        }
    }

    // CR 613.1b, 613.1d: the enchanted artifact is controlled by the Aura's controller (layer 2) and is legendary (layer 4)
    @Test
    fun inBolassClutchesTakesAPermanentAndMakesItLegendary() = scenario(players = 3) {
        alice.battlefield(*Array(6) { "Island" })
        bob.battlefield(anvil)
        alice.hand(grip)
        alice.casts(grip, target = anvil)
        resolveAll()
        expect {
            anvil.controller shouldBe alice.id
            assertTrue(legendary(card(anvil)))
        }
    }

    // CR 707.2, 707.9b: the token copies the equipped legendary creature but isn't legendary, so both stay (CR 704.5j); CR 611.2a: it has haste
    @Test
    fun helmOfTheHostCopiesTheEquippedCreatureNonlegendary() = scenario {
        alice.battlefield(captain, crown)
        attach(crown, captain)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        val copy = tokens(captain).single()
        expect {
            alice.battlefield.names.count { it == captain } shouldBe 2
            assertTrue(!legendary(CardRef(copy, "copy")))
            CardRef(copy, "copy") hasKeyword Keyword.Haste.kind
            CardRef(copy, "copy").power shouldBe 2
        }
    }

    // CR 609.3: unattached, there is no equipped creature to copy: no token
    @Test
    fun helmOfTheHostUnattachedMakesNoToken() = scenario {
        alice.battlefield(captain, crown)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        assertEquals(0, tokens(captain).size)
    }

    // CR 615.10: 2 of each source's damage is prevented separately: the two blockers' 2 and 3 become 0 and 1, so the 2/2 survives
    @Test
    fun shieldOfTheRealmPreventsTwoOfEachSourcesDamage() = scenario {
        alice.battlefield(squire, buckler)
        attach(buckler, squire)
        bob.battlefield(aurochs, drake)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(aurochs to squire, drake to squire)
        var guard = 10
        while (pending !is Decision.Divide && guard-- > 0) allPass()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            squire.zone shouldBe Zone.Battlefield
            squire.view.obj?.damage shouldBe 1
        }
    }

    // CR 702.6c: "Equip legendary creature" may target only a legendary creature you control; CR 613.4c, 109.5: +1/+1 for each land its
    // controller controls
    @Test
    fun blackbladeEquipsOnlyALegendaryCreatureForThree() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", captain, squire, heirblade)
        alice.activates(heirblade, ability = 0)
        assertEquals(listOf(target(captain)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(captain))))
        playOut()
        expect {
            captain.power shouldBe 5
            captain.toughness shouldBe 5
            squire.power shouldBe 2
        }
    }

    // CR 702.6a, 702.6d: "Equip {7}" may target any creature you control
    @Test
    fun blackbladeEquipsAnyCreatureForSeven() = scenario {
        alice.battlefield(*Array(7) { "Plains" }, captain, squire, heirblade)
        alice.activates(heirblade, ability = 1)
        assertEquals(setOf(target(captain), target(squire)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(squire))))
        playOut()
        expect {
            squire.power shouldBe 9
            squire.toughness shouldBe 9
        }
    }

    // CR 603.10a: the trigger looks back to the creature the Equipment was attached to; CR 701.3a: it is attached to a creature you control
    @Test
    fun forebearsBladeMovesToAnotherCreatureWhenTheEquippedOneDies() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", squire, aurochs, adept, edge)
        attach(edge, squire)
        bob.battlefield(drake)
        alice.hand(doom)
        expect {
            squire.power shouldBe 5
            squire hasKeyword Keyword.Trample.kind
        }
        alice.casts(doom, target = squire)
        resolveAll()
        assertEquals(setOf(target(aurochs), target(adept)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(aurochs))))
        resolveAll()
        expect {
            squire.zone shouldBe Zone.Graveyard
            aurochs.power shouldBe 5
            aurochs.toughness shouldBe 2
            aurochs hasKeyword Keyword.Vigilance.kind
            aurochs hasKeyword Keyword.Trample.kind
        }
    }

    // CR 113.10, 608.2h: in the granted ability "this creature" is the creature that has it: a Wizard deals 2; moved to a non-Wizard, it deals 1
    @Test
    fun sorcerersWandDealsTwoFromAWizardOnly() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", adept, squire, rod)
        attach(rod, adept)
        alice.activates(adept, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 18 }
        alice.activates(rod, target = squire)
        playOut()
        alice.activates(squire, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 18
        }
    }
}
