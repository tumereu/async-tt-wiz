package arcanum.engine.sets.m15

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** M15 chunk 04b, played: a return at the owner's next upkeep, an Aura searched for in three zones, a mana value equal to this creature's counters, every
 * hand and graveyard shuffled away, lands found that become creatures, an Aura becoming attached to this creature, a spell of a colour or a land of its
 * type, combat damage dealt to this creature. The cards are invented, with the real cards' oracle text. */
class M15Chunk04bUnreadCardsScenariosTest {
    private val colossus = Cards.invent("Mossgrave Colossus", "{4}{G}{G}", "Creature — Plant Elemental",
        "When this creature dies, return it to the battlefield tapped under its owner's control at the beginning of their next upkeep.", "7/2")
    private val giant = Cards.invent("Loomwise Giant", "{6}{W}", "Creature — Giant Monk",
        "When this creature enters, you may search your graveyard, hand, and/or library for an Aura card and put it onto the battlefield attached to this creature. If you search your library this way, shuffle.", "4/4")
    private val orsan = Cards.invent("Orsan, Ballad Keeper", "{2}{G}", "Legendary Creature — Human Rogue Bard",
        "{2}{G}, {T}, Put a verse counter on Orsan: Search your library for a creature card with mana value equal to the number of verse counters on Orsan, put it onto the battlefield, then shuffle.", "2/3")
    private val vaelin = Cards.invent("Vaelin, Pact of Ages", "{2}{U}{U}", "Legendary Planeswalker — Jace", """
        [+1]: Look at the top two cards of your library. Put one of them into your graveyard.
        [−3]: Return another target nonland permanent to its owner's hand.
        [−8]: Each player shuffles their hand and graveyard into their library. You draw seven cards.
    """.trimIndent(), loyalty = "5")
    private val sylwen = Cards.invent("Sylwen, Rootcaller", "{3}{G}{G}", "Legendary Planeswalker — Nissa", """
        [+1]: Target land you control becomes a 4/4 Elemental creature with trample. It's still a land.
        [+1]: Untap up to four target Forests.
        [−7]: Search your library for any number of basic land cards, put them onto the battlefield, then shuffle. Those lands become 4/4 Elemental creatures with trample. They're still lands.
    """.trimIndent(), loyalty = "3")
    private val shaman = Cards.invent("Clutchward Shaman", "{3}{R}", "Creature — Human Shaman",
        "Whenever an Aura becomes attached to this creature, create a 2/2 red Dragon creature token with flying. It has \"{R}: This creature gets +1/+0 until end of turn.\"", "2/3")
    private val rod = Cards.invent("Rod of the Grave Adept", "{3}", "Artifact", "Whenever you cast a black spell or a Swamp you control enters, you gain 1 life.")
    private val rampart = Cards.invent("Rampart of Vitality", "{1}{W}", "Creature — Wall", """
        Defender (This creature can't attack.)
        Whenever this creature is dealt combat damage, you gain that much life.
    """.trimIndent(), "0/4")

    // what they are played with
    private val slay = Cards.invent("Nightmire Rite", "{B}", "Instant", "Destroy target creature.")
    private val bolt = Cards.invent("Cinderseam Bolt", "{R}", "Instant", "Cinderseam Bolt deals 3 damage to any target.")
    private val steal = Cards.invent("Borrowed Allegiance Writ", "{U}", "Sorcery", "Gain control of target creature.")
    private val unearth = Cards.invent("Hollow Tome Shade", "{0}", "Instant", "Exile target card from a graveyard.")
    private val fade = Cards.invent("Winking Out", "{U}", "Instant", "Target creature phases out.")
    private val vow = Cards.invent("Gilded Antler Vow", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val seal = Cards.invent("Fallow Ground Seal", "{G}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: Add {C}.\"")
    private val hoop = Cards.invent("Steel Buckler Hoop", "{1}", "Artifact — Equipment", "Equipped creature gets +0/+1.\nEquip {0}")
    private val grazer = Cards.invent("Tanglewool Grazer", "{G}", "Creature — Goat", pt = "1/1")
    private val ox = Cards.invent("Bramblehide Ox", "{1}{G}", "Creature — Ox", pt = "3/3")
    private val brute = Cards.invent("Hulking Quarry Brute", "{4}{R}", "Creature — Giant", pt = "6/6")
    private val raider = Cards.invent("Twinblade Raider", "{1}{R}", "Creature — Human Warrior", "Double strike", "2/2")
    private val fen = Cards.invent("Sunken Fen Hollow", null, "Land — Swamp Forest")
    private val tilling = Cards.invent("Boundless Tilling", "{G}", "Sorcery", "Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.")
    private val watcher = Cards.invent("Tilled Acre Watcher", "{G}", "Enchantment", "Whenever a land you control enters, you gain 1 life.")
    private val sentry = Cards.invent("Muster Bell Sentry", "{W}", "Enchantment", "Whenever a creature you control enters, you gain 10 life.")

    private val verse = CounterKind.Named("verse")
    private fun Scenario.libraries(cards: Int = 6) = listOf(alice, bob, carol).forEach { it.library(*Array(cards) { "Plains" }) }

    // ---- The Colossus: back at its owner's next upkeep

    // CR 603.7b, 110.2a, 110.5b: whoever controlled it, not at another player's upkeep, and under its owner's control
    @Test
    fun theColossusReturnsTappedAtItsOwnersUpkeep() {
        for (stolen in listOf(false, true)) scenario(players = 3) {
            libraries()
            alice.battlefield(colossus)
            bob.hand(slay, steal)
            turn(2, active = bob)
            if (stolen) {
                bob.castsWithoutCosts(steal, target = colossus)
                resolveAll()
                expect { colossus.controller shouldBe bob.id }
            }
            bob.castsWithoutCosts(slay, target = colossus)
            resolveAll()
            advanceTo(TurnStep.Upkeep, turn = 3)
            resolveAll()
            expect { colossus.zone shouldBe Zone.Graveyard }
            advanceTo(TurnStep.Upkeep, turn = 4)
            resolveAll()
            expect {
                colossus.zone shouldBe Zone.Battlefield
                colossus.controller shouldBe alice.id
                colossus.tapped shouldBe true
            }
        }
    }

    // CR 603.7b: "next": not in the upkeep it dies in
    @Test
    fun theColossusDyingInItsOwnersUpkeepWaitsForTheNextOne() = scenario(players = 3) {
        libraries()
        alice.battlefield(colossus)
        alice.hand(slay)
        turn(3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 4)
        alice.castsWithoutCosts(slay, target = colossus)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 6)
        resolveAll()
        expect { colossus.zone shouldBe Zone.Graveyard }
        advanceTo(TurnStep.Upkeep, turn = 7)
        resolveAll()
        expect { colossus.zone shouldBe Zone.Battlefield }
    }

    // CR 603.7c, 400.7: once it left the graveyard it isn't found
    @Test
    fun theColossusExiledFromTheGraveyardStaysExiled() = scenario {
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains", "Plains", "Plains")
        alice.battlefield(colossus)
        alice.hand(slay, unearth)
        alice.castsWithoutCosts(slay, target = colossus)
        resolveAll()
        alice.castsWithoutCosts(unearth, target = colossus)
        resolveAll()
        advanceTo(TurnStep.Draw, turn = 3)
        expect { colossus.zone shouldBe Zone.Exile }
    }

    // ---- The Giant: an Aura put onto the battlefield attached to it

    // CR 701.23a, 303.4f
    @Test
    fun theGiantWearsAnAuraFromTheLibraryOrTheHand() {
        for (zone in listOf("library", "hand")) scenario {
            alice.hand(giant)
            if (zone == "hand") alice.hand(vow) else alice.library("Island", vow, "Forest")
            alice.castsWithoutCosts(giant)
            playOut(vow, options = listOf(zone))
            expect {
                vow.zone shouldBe Zone.Battlefield
                giant.power shouldBe 5
            }
        }
    }

    // CR 303.4i: what can't enchant it stays where it is, though there is a land it could enchant
    @Test
    fun anAuraThatCantEnchantTheGiantStaysInTheGraveyard() = scenario {
        alice.battlefield("Forest")
        alice.hand(giant)
        alice.graveyard(seal)
        alice.castsWithoutCosts(giant)
        playOut(seal, options = listOf("graveyard"))
        expect { seal.zone shouldBe Zone.Graveyard }
    }

    // CR 303.4i, 702.26b: dead or phased out as its trigger resolves, there is nothing to attach the Aura to; it doesn't go onto another creature
    @Test
    fun anAuraForAGiantThatIsGoneStaysInTheGraveyard() {
        for (answer in listOf(slay, fade)) scenario {
            alice.battlefield(ox)
            alice.hand(giant, answer)
            alice.graveyard(vow)
            alice.castsWithoutCosts(giant)
            allPass()
            alice.castsWithoutCosts(answer, target = giant)
            playOut(vow, ox, options = listOf("graveyard"))
            expect {
                vow.zone shouldBe Zone.Graveyard
                ox.power shouldBe 3
            }
        }
    }

    // ---- Orsan: as many verse counters as the ability finds then

    // CR 602.2b, 601.2h, 608.2h: this activation's counter counts, also when Orsan is gone by then
    @Test
    fun orsanFindsACreatureOfItsVerseCount() {
        for (before in listOf(0, 1)) for (killed in listOf(false, true)) scenario {
            alice.battlefield(orsan, counters = if (before == 0) emptyList() else listOf(verse to before))
            alice.battlefield("Forest", "Forest", "Forest")
            alice.library(brute, grazer, "Island", ox)
            bob.hand(slay)
            val wanted = if (before == 0) grazer else ox
            alice.activates(orsan)
            if (killed) {
                alice.passes()
                bob.castsWithoutCosts(slay, target = orsan)
            }
            resolveAll()
            assertEquals(listOf(card(wanted)), decision<Decision.ChooseObjects>().options)
            alice.chooses(wanted)
            resolveAll()
            expect { wanted.zone shouldBe Zone.Battlefield }
        }
    }

    // ---- Vaelin: every hand and graveyard into its owner's library

    // CR 400.3, 701.24, 704.5i: with no loyalty left it is in the graveyard by then and shuffled in too; only its controller draws
    @Test
    fun vaelinShufflesEveryHandAndGraveyardAway() = scenario(players = 3) {
        libraries(cards = 8)
        alice.battlefield(vaelin, counters = listOf(CounterKind.Loyalty to 8))
        alice.hand("Island")
        bob.hand("Island", "Island")
        bob.graveyard("Swamp")
        carol.graveyard("Swamp", "Swamp")
        alice.activates(vaelin, ability = 2)
        resolveAll()
        expect {
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 3
            alice.graveyard.size shouldBe 0
            bob.hand.size shouldBe 0
            bob.graveyard.size shouldBe 0
            bob.library.size shouldBe 11
            carol.graveyard.size shouldBe 0
            carol.library.size shouldBe 10
        }
    }

    // ---- Sylwen: the lands found are creatures for good

    // CR 603.6a, 608.2c: they enter as lands and only then become creatures; CR 611.2a, 611.2c, 205.1b: on later turns too, those lands alone
    @Test
    fun sylwensLandsStayCreatures() = scenario {
        bob.library("Plains", "Plains")
        alice.battlefield(sylwen, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(watcher, sentry, "Mountain")
        alice.library("Forest", "Island", "Swamp", "Swamp")
        alice.activates(sylwen, ability = 2)
        playOut("Forest", "Island")
        expect {
            alice.life shouldBe 22
            alice.library.size shouldBe 2
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect {
            for (land in listOf("Forest", "Island")) {
                land.power shouldBe 4
                land.toughness shouldBe 4
                land.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
                land hasKeyword Keyword.Trample.kind
            }
            "Mountain".types shouldBe listOf(CardType.Land)
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Forest", "Island")
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 12 }
    }

    // CR 701.23b: none found: only a shuffle
    @Test
    fun sylwenMayFindNoLand() = scenario {
        alice.battlefield(sylwen, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Forest", "Island")
        alice.activates(sylwen, ability = 2)
        playOut()
        expect { alice.library.size shouldBe 2 }
    }

    // ---- The Shaman: a Dragon for each Aura

    // CR 603.2e, 303.4f: anyone's Aura that enters attached to it; not one on another creature, nor an Equipment
    @Test
    fun theShamanMakesADragonForAnyonesAura() = scenario {
        bob.library("Plains", "Plains")
        alice.battlefield(shaman, ox, hoop, "Mountain")
        alice.hand(vow)
        bob.hand(vow)
        alice.activates(hoop, target = shaman)
        resolveAll()
        expect { shaman.toughness shouldBe 4 }
        assertEquals(0, tokens("Dragon Token").size)
        alice.castsWithoutCosts(vow, target = shaman)
        resolveAll()
        val dragon = tokens("Dragon Token").single()
        alice.activates("Dragon Token", paying = listOf("Mountain"))
        resolveAll()
        expect {
            CardRef(dragon, "Dragon Token").power shouldBe 3
            CardRef(dragon, "Dragon Token") hasKeyword Keyword.Flying.kind
            shaman.power shouldBe 3
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(vow, target = shaman)
        resolveAll()
        assertEquals(2, tokens("Dragon Token").size)
        expect { CardRef(tokens("Dragon Token").last(), "Dragon Token").controller shouldBe alice.id }
    }

    // CR 603.2e
    @Test
    fun theShamanIgnoresAnAuraOnAnotherCreature() = scenario {
        alice.battlefield(shaman, ox)
        alice.hand(vow)
        alice.castsWithoutCosts(vow, target = ox)
        resolveAll()
        assertEquals(0, tokens("Dragon Token").size)
    }

    // ---- The Rod: a black spell or a Swamp

    // CR 603.2, 105.2, 305.6: your black spell and any land of the type Swamp, not another colour's spell or another land
    @Test
    fun theRodSeesYourBlackSpellsAndSwamps() {
        for ((name, gained) in listOf(slay to 1, fade to 0, "Swamp" to 1, fen to 1, "Forest" to 0)) scenario {
            alice.battlefield(rod, ox)
            alice.hand(name)
            if (name == slay || name == fade) alice.castsWithoutCosts(name, target = ox) else alice.plays(name)
            resolveAll()
            expect { alice.life shouldBe 20 + gained }
        }
    }

    // CR 109.5: not another player's
    @Test
    fun theRodIgnoresOtherPlayersSpellsAndSwamps() = scenario(players = 3) {
        alice.battlefield(rod, ox)
        bob.hand(slay, "Swamp")
        turn(2, active = bob)
        bob.castsWithoutCosts(slay, target = ox)
        resolveAll()
        bob.plays("Swamp")
        resolveAll()
        expect { listOf(alice, bob, carol).map { it.life } shouldBe listOf(20, 20, 20) }
    }

    // CR 603.2c: once for each of two that enter at once
    @Test
    fun theRodTriggersForEachSwamp() = scenario {
        alice.battlefield(rod)
        alice.hand(tilling)
        alice.library("Swamp", "Swamp", "Plains")
        alice.castsWithoutCosts(tilling)
        playOut("Swamp", "Swamp")
        expect { alice.life shouldBe 22 }
    }

    // ---- The Rampart: life for combat damage

    // CR 510.2, 120.3: all the damage dealt, also when it is lethal; each combat damage step is its own (CR 510.4)
    @Test
    fun theRampartGainsTheCombatDamageItIsDealt() {
        for ((attacker, gained) in listOf(ox to 3, brute to 6, raider to 4)) scenario {
            alice.battlefield(attacker)
            bob.battlefield(rampart)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(attacker)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(rampart to attacker)
            resolveAll()
            advanceTo(TurnStep.PostcombatMain)
            expect {
                bob.life shouldBe 20 + gained
                rampart.zone shouldBe if (attacker == ox) Zone.Battlefield else Zone.Graveyard
            }
        }
    }

    // CR 120.2: a spell's damage isn't combat damage
    @Test
    fun theRampartGainsNothingFromASpellsDamage() = scenario {
        alice.battlefield(rampart)
        bob.hand(bolt)
        bob.castsWithoutCosts(bolt, target = rampart)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }
}
