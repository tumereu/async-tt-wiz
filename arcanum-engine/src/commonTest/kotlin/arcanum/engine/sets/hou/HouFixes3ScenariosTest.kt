package arcanum.engine.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Destination
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hour of Devastation's third fixes: what an effect does to the objects it put somewhere finds them as the new objects they became, wherever a replacement
 * effect sent them (CR 400.7j): attached, put into a hand after all, or played. */
class HouFixes3ScenariosTest {
    private val creature = ObjectFilter.Type(CardType.Creature)
    private val land = ObjectFilter.Type(CardType.Land)

    /** An enchantment with "If a [filter] you own would be put into [zone] (from [from]), put it into [to] instead." */
    private fun diversion(name: String, filter: ObjectFilter, zone: Zone, to: Zone, from: Zone? = null) = Cards.define(name, CardDefinition(Layout.Normal, listOf(
        FaceDefinition(name, ManaCost.parse("{2}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.And(listOf(filter, ObjectFilter.OwnedBy(PlayerFilter.You))), from = from, to = zone),
            modify = listOf(Modification.ChangeDestination(Destination(to))))), Affected.Objects(Objects.Self)))))))

    private val graveInstead = diversion("Houfix Pit", creature, Zone.Exile, Zone.Graveyard)
    private val commandInstead = diversion("Houfix Recall", creature, Zone.Exile, Zone.Command)
    private val landsToGrave = diversion("Houfix Bog", land, Zone.Exile, Zone.Graveyard)
    private val handInstead = diversion("Houfix Clutch", creature, Zone.Exile, Zone.Hand)
    private val shelfInstead = diversion("Houfix Cubby", creature, Zone.Exile, Zone.Library)
    private val creaturesShutOut = diversion("Houfix Barred Gate", creature, Zone.Battlefield, Zone.Exile, from = Zone.Library)
    private val landsShutOut = diversion("Houfix Sunken Gate", land, Zone.Battlefield, Zone.Exile, from = Zone.Library)
    private val landsNotHeld = diversion("Houfix Spilt Palm", land, Zone.Hand, Zone.Exile)
    private val shield = ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Artifact), ObjectFilter.Named("Houfix Buckler")))
    private val shieldsShutOut = diversion("Houfix Rust Gate", shield, Zone.Battlefield, Zone.Exile, from = Zone.Library)
    private val notShelved = diversion("Houfix Ash Shelf", ObjectFilter.Any, Zone.Library, Zone.Graveyard, from = Zone.Battlefield)

    private val elf = Cards.invent("Houfix Elf", "{0}", "Creature — Elf", "", "1/1")
    private val ox = Cards.invent("Houfix Bullock", "{1}{W}", "Creature — Ox", "", "2/4")
    private val pebble = Cards.invent("Houfix Pebble", "{0}", "Artifact", "")

    private fun Scenario.castable(player: ScenarioPlayer) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }.toSet()

    // ---- Done to what was put there "this way" (CR 400.7j, 614.6)

    private val armorer = Cards.invent("Houfix Armorer", "{0}", "Creature — Human Samurai", "When this creature enters, look at the top six cards of your library. " +
        "You may put any number of Equipment cards from among them onto the battlefield. Put the rest on the bottom of your library in a random order. When you put " +
        "one or more Equipment onto the battlefield this way, you may attach one of them to a Samurai you control.", "2/2")
    private val spear = Cards.invent("Houfix Spear", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {5}")
    private val buckler = Cards.invent("Houfix Buckler", "{1}", "Artifact — Equipment", "Equipped creature gets +0/+3.\nEquip {5}")

    // CR 400.7j, 614.6: an Equipment put onto the battlefield is attached; the one exiled instead isn't among "them"
    @Test
    fun anEquipmentPutOntoTheBattlefieldIsAttachedOneExiledInsteadIsNot() {
        for ((enchantment, toughness) in listOf(shieldsShutOut to 2, pebble to 5)) scenario {
            alice.battlefield(enchantment)
            alice.hand(armorer)
            alice.library(spear, buckler, "Forest")
            alice.casts(armorer)
            // the first pick that can be chosen is attached: the buckler if it is there, otherwise nothing or the spear
            playOut(buckler, spear, armorer)
            expect {
                spear.zone shouldBe Zone.Battlefield
                buckler.zone shouldBe (if (enchantment == shieldsShutOut) Zone.Exile else Zone.Battlefield)
                armorer.toughness shouldBe toughness
                armorer.power shouldBe (if (enchantment == shieldsShutOut) 3 else 2)
            }
        }
    }

    // ---- "If you didn't put it there, …" (CR 400.7j, 608.2c, 614.6)

    private val burst = Cards.invent("Houfix Breakout", "{0}", "Sorcery", "Look at the top six cards of your library. You may reveal a creature card from among " +
        "them. If that card has mana value 2 or less, you may put it onto the battlefield and it gains haste until end of turn. If you didn't put the revealed " +
        "card onto the battlefield this way, put it into your hand. Put the rest on the bottom of your library in a random order.")
    private val reef = Cards.invent("Houfix Reef", "{0}", "Creature — Elemental", "When this creature enters, look at the top card of your library. If it's a land " +
        "card, you may put it onto the battlefield tapped. If you don't put the card onto the battlefield, put it into your hand.", "1/1")
    private val botanist = Cards.invent("Houfix Botanist", "{0}", "Sorcery", "Look at the top card of your library. If it's a land card, you may reveal it and " +
        "put it into your hand. If you don't put the card into your hand, you may put it into your graveyard.")
    private val clash = Cards.invent("Houfix Clash", "{0}", "Sorcery", "Choose target nonland permanent. Its owner may put it on top of their library. If they do, " +
        "Houfix Clash deals 2 damage to them. If they didn't put the card on top of their library, they put it on the bottom.")

    // CR 400.7j: exiled instead of entering, the revealed card is found in exile; put there, it stays; declined, it goes from the library
    @Test
    fun aRevealedCardThatDidntEnterGoesToTheHand() {
        for ((enchantment, may, zone) in listOf(Triple(creaturesShutOut, true, Zone.Hand), Triple(pebble, true, Zone.Battlefield), Triple(pebble, false, Zone.Hand))) scenario {
            alice.battlefield(enchantment)
            alice.hand(burst)
            alice.library("Forest", elf, "Forest")
            alice.casts(burst)
            playOut(elf, may = may)
            expect { elf.zone shouldBe zone }
            assertEquals(2, state.player(alice.id).library.size, "with $enchantment")
        }
    }

    // CR 400.7j, 614.6: the same where putting it there is the choice itself
    @Test
    fun aLandThatDidntEnterGoesToTheHand() {
        for ((enchantment, may, zone) in listOf(Triple(landsShutOut, true, Zone.Hand), Triple(pebble, true, Zone.Battlefield), Triple(pebble, false, Zone.Hand))) scenario {
            alice.battlefield(enchantment)
            alice.hand(reef)
            alice.library("Island", "Forest")
            alice.casts(reef)
            playOut(may = may)
            expect { "Island".zone shouldBe zone }
        }
    }

    // CR 400.7j, 614.6: exiled instead of put into the hand, it may still be put into the graveyard
    @Test
    fun aLandThatDidntReachTheHandMayGoToTheGraveyard() {
        for ((enchantment, zone) in listOf(landsNotHeld to Zone.Graveyard, pebble to Zone.Hand)) scenario {
            alice.battlefield(enchantment)
            alice.hand(botanist)
            alice.library("Island", "Forest")
            alice.casts(botanist)
            playOut()
            expect { "Island".zone shouldBe zone }
        }
    }

    // CR 400.7j, 614.6: put into the graveyard instead of on top, it is put on the bottom from there; its owner did choose to (2 damage)
    @Test
    fun aPermanentThatDidntReachTheTopGoesToTheBottom() {
        for ((enchantment, last) in listOf(notShelved to ox, pebble to "Forest")) scenario {
            alice.hand(clash)
            bob.battlefield(enchantment, ox)
            bob.library("Island", "Forest")
            alice.casts(clash, target = ox)
            playOut()
            val library = state.player(bob.id).library.map { nameOf(state.objOrThrow(it)) }
            assertEquals(3, library.size, "with $enchantment")
            assertEquals(last, library.last())
            expect { bob.life shouldBe 18 }
        }
    }

    // ---- "When you do" (CR 603.12)

    private val specter = Cards.invent("Houfix Specter", "{0}", "Creature — Specter", "When this creature enters, you may exile one or more creature cards from your " +
        "graveyard. When you do, each other creature gets -X/-X until end of turn, where X is the number of cards exiled this way.", "3/3")

    // CR 603.12, 614.6: put into the hand instead, no card was exiled, but the player did what the ability asks about: it triggers, with X = 0
    @Test
    fun whenYouDoTriggersThoughNoCardArrived() {
        for ((enchantment, may, seen) in listOf(Triple(handInstead, true, true to 4), Triple(pebble, true, true to 3), Triple(pebble, false, false to 4))) scenario {
            alice.battlefield(enchantment)
            alice.graveyard(elf)
            bob.battlefield(ox)
            alice.hand(specter)
            alice.casts(specter)
            allPass()
            allPass()
            var triggered = false
            var guard = 10
            while (guard-- > 0 && (pending != null || state.stack.isNotEmpty())) {
                if (pending == null) { triggered = true; break }
                when (val d = pending) {
                    is arcanum.engine.decision.Decision.May -> answer(arcanum.engine.decision.Answer.YesNo(may))
                    is arcanum.engine.decision.Decision.ChooseObjects -> answer(arcanum.engine.decision.Answer.Objects(d.options.take(1)))
                    else -> break
                }
            }
            assertEquals(seen.first, triggered, "with $enchantment")
            playOut()
            expect { ox.toughness shouldBe seen.second }
        }
    }

    // ---- "You may play that card" (CR 400.7j, 601.3)

    private val saurian = Cards.invent("Houfix Saurian", "{0}", "Sorcery", "Exile the top two cards of your library. You may play them this turn. If you exiled a land " +
        "card this way, create a 3/1 red Dinosaur creature token. If you exiled a nonland card this way, create a Treasure token.")
    private val spark = Cards.invent("Houfix Spark", "{0}", "Sorcery", "Exile the top card of your library. You may play that card this turn.")
    private val hoard = Cards.invent("Houfix Hoard", "{0}", "Sorcery", "Exile the top two cards of your library. You may play cards exiled this way until the end of your next turn.")
    private val keep = Cards.invent("Houfix Keep", "{0}", "Sorcery", "Exile the top card of your library. You may play that card for as long as it remains exiled.")

    // CR 400.7j, 601.3: both cards may be played, the creature from the graveyard it was put into; CR 614.6: only the land was exiled this way
    @Test
    fun aCardPutElsewhereMayStillBePlayedButWasntExiledThisWay() {
        for ((enchantment, treasures) in listOf(graveInstead to 0, pebble to 1)) scenario {
            alice.battlefield(enchantment)
            alice.hand(saurian)
            alice.library(elf, "Island", "Forest")
            alice.casts(saurian)
            playOut()
            assertEquals(1, tokens("Dinosaur Token").size)
            assertEquals(treasures, tokens("Treasure Token").size, "with $enchantment")
            alice.casts(elf)
            playOut()
            alice.plays("Island")
            expect {
                elf.zone shouldBe Zone.Battlefield
                "Island".zone shouldBe Zone.Battlefield
            }
        }
    }

    // CR 400.7j: a land put into the graveyard instead is played from there, and only by the player told they may
    @Test
    fun aLandPutElsewhereIsPlayedFromThere() = scenario(players = 3) {
        alice.battlefield(landsToGrave)
        alice.hand(spark)
        alice.library("Island", "Forest")
        alice.graveyard("Swamp")
        alice.casts(spark)
        playOut()
        val lands = listOf(alice, bob, carol).map { p -> Engine.options(state, p.id).filterIsInstance<Input.PlayLand>().map { nameOf(state.objOrThrow(it.card)) } }
        assertEquals(listOf(listOf("Island"), emptyList(), emptyList()), lands)
        alice.plays("Island")
        expect { "Island".zone shouldBe Zone.Battlefield }
    }

    // CR 400.7j, 614.6: "that card" is found in the public zone it went to (the command zone too), not in a hidden one (cast there as any card in a hand);
    // "cards exiled this way" and "for as long as it remains exiled" are about cards in exile
    @Test
    fun onlyThatCardIsFoundElsewhere() {
        for ((spell, enchantment, found) in listOf(
            Triple(spark, graveInstead, true), Triple(spark, commandInstead, true), Triple(spark, pebble, true),
            Triple(hoard, graveInstead, false), Triple(hoard, pebble, true),
            Triple(keep, graveInstead, false), Triple(keep, commandInstead, false), Triple(keep, pebble, true),
        )) scenario {
            alice.battlefield(enchantment)
            alice.hand(spell)
            alice.library(elf, "Forest")
            alice.casts(spell)
            playOut()
            assertEquals(if (found) setOf(elf) else emptySet(), castable(alice), "$spell with $enchantment")
        }
    }

    private val heist = Cards.invent("Houfix Heist", "{0}", "Sorcery", "Target opponent exiles the top card of their library. You may play that card this turn.")

    // CR 400.7j: put into a hand or a library instead, hidden zones, that card isn't found: another player's isn't cast at all, one's own only as any card in
    // the hand (with no permission)
    @Test
    fun thatCardIsntFoundInAHiddenZone() {
        for ((enchantment, found) in listOf(handInstead to false, shelfInstead to false, graveInstead to true, pebble to true)) scenario(players = 3) {
            alice.hand(heist)
            bob.battlefield(enchantment)
            bob.library(elf, "Forest")
            alice.casts(heist, target = "bob")
            playOut()
            assertEquals(if (found) setOf(elf) else emptySet(), castable(alice), "with $enchantment")
        }
        for ((enchantment, zone) in listOf(handInstead to Zone.Hand, shelfInstead to Zone.Library)) scenario {
            alice.battlefield(enchantment)
            alice.hand(spark)
            alice.library(elf, "Forest")
            alice.casts(spark)
            playOut()
            expect { elf.zone shouldBe zone }
            val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
            assertEquals(if (zone == Zone.Hand) listOf(null) else emptyList(), casts.map { it.way.permission }, "with $enchantment")
        }
    }

    private val forge = Cards.invent("Houfix Forge", "{1}", "Enchantment", "{0}: Exile the top card of your library. You may play that card this turn. When you play a card " +
        "this way, Houfix Forge deals 2 damage to each player.")

    // CR 400.7j, 603.7c: played from the graveyard it was put into instead, it is still the card played this way
    @Test
    fun aCardPlayedFromElsewhereWasPlayedThisWay() {
        for (enchantment in listOf(graveInstead, landsToGrave, pebble)) for (card in listOf(elf, "Island")) scenario(players = 3) {
            alice.battlefield(forge, enchantment)
            alice.library(card, "Forest")
            alice.activates(forge)
            playOut()
            if (card == elf) alice.casts(elf) else alice.plays("Island")
            playOut()
            expect {
                card.zone shouldBe Zone.Battlefield
                alice.life shouldBe 18
                bob.life shouldBe 18
                carol.life shouldBe 18
            }
        }
    }

    private val masked = Cards.invent("Houfix Masked Brute", "{1}", "Creature — Bear", "{0}, Exile this card from your hand: Target land gains \"{T}: Add {R}\" until this " +
        "card is cast from exile. You may cast this card for as long as it remains exiled.", "2/2")
    private val urn = Cards.invent("Houfix Urn", "{0}", "Artifact", "When this artifact enters, exile all creature cards with mana value 3 or less from your graveyard until this " +
        "artifact leaves the battlefield.\n{0}: Until end of turn, you may cast a creature spell from among cards exiled with this artifact without paying its mana cost.")

    // CR 614.6, 607.2a: a card put into the command zone instead doesn't remain exiled, and wasn't exiled with the artifact
    @Test
    fun aCardThatRemainsExiledOrIsExiledWithAPermanentIsInExile() {
        for ((enchantment, found) in listOf(commandInstead to false, pebble to true)) {
            scenario {
                alice.battlefield(enchantment, "Forest", "Forest")
                alice.hand(masked)
                alice.activates(masked, target = "Forest")
                playOut()
                assertEquals(if (found) setOf(masked) else emptySet(), castable(alice), "$masked with $enchantment")
            }
            scenario {
                alice.battlefield(enchantment)
                alice.hand(urn)
                alice.graveyard(elf)
                alice.casts(urn)
                playOut()
                alice.activates(urn)
                playOut()
                assertEquals(if (found) setOf(elf) else emptySet(), castable(alice), "$urn with $enchantment")
            }
        }
    }

    // CR 400.7: once it moves again it is a new object the permission isn't about
    @Test
    fun aCardThatMovesAgainIsntFound() {
        for ((enchantment, zone) in listOf(pebble to Zone.Graveyard, graveInstead to Zone.Exile)) scenario {
            alice.battlefield(enchantment)
            alice.hand(spark)
            alice.library(elf, "Forest")
            alice.casts(spark)
            playOut()
            assertEquals(setOf(elf), castable(alice))
            move(elf, zone)
            assertEquals(emptySet(), castable(alice), "with $enchantment")
        }
    }
}
