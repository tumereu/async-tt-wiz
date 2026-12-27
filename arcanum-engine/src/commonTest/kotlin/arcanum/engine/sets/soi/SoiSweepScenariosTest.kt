package arcanum.engine.sets.soi

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.sentry
import arcanum.engine.sets.tdm.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** SOI sweep: siblings of the faults the set's cards showed, played with invented cards before a card shows them. */
class SoiSweepScenariosTest {
    private fun sorcery(name: String, vararg steps: Step, targets: List<TargetSlot> = emptyList()) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{0}"), types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(targets = targets, steps = steps.toList())))))))

    // ---- What one instruction does to several is one event; what is done several times is several (CR 608.2f, 701)

    private val tribute = Cards.invent("Soi Sweep Tribute", "{0}", "Sorcery",
        "Each opponent may sacrifice a creature. Soi Sweep Tribute deals 3 damage to each opponent who didn't.")
    private val stoker = Cards.invent("Soi Sweep Stoker", "{R}", "Creature — Devil", "Whenever a source deals damage to one or more players, you gain 1 life.", "1/1")

    // CR 608.2f, 120.4: the damage to each opponent who didn't is dealt at once: one source, one event
    @Test
    fun damageToEachWhoDidntIsOneEvent() = scenario(players = 3) {
        alice.battlefield(stoker)
        alice.hand(tribute)
        alice.casts(tribute)
        playOut()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 17, 17) }
    }

    // CR 608.2c: only those who didn't
    @Test
    fun onlyThoseWhoDidntAreDealtDamage() = scenario(players = 3) {
        alice.battlefield(stoker)
        bob.battlefield(drudge)
        alice.hand(tribute)
        alice.casts(tribute)
        playOut()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 20, 17)
            bob.graveyard.names shouldBe listOf(drudge)
        }
    }

    private val scouting = Cards.invent("Soi Sweep Scouting", "{0}", "Sorcery", "Target creature explores, then it explores again.")
    private val tally = Cards.invent("Soi Sweep Tally", "{1}", "Enchantment", "Whenever you put one or more +1/+1 counters on a creature you control, you gain 1 life.")

    // CR 701.44a, 603.2c: two explorations are two events, each putting its own counter
    @Test
    fun exploringTwicePutsCountersTwice() = scenario {
        alice.battlefield(tally, hauler)
        alice.hand(scouting)
        alice.library(lantern, damp, "Forest")
        alice.casts(scouting, target = hauler)
        playOut()
        expect {
            alice.life shouldBe 22
            hauler.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
        }
    }

    /** "Investigate twice. Sacrifice those Clues." */
    private val hastyInquiry = sorcery("Soi Sweep Hasty Inquiry",
        Step.Do(Effect.Action(KeywordAction.Investigate(Value.Fixed(2)), bind = "clues")),
        Step.Do(Effect.Sacrifice(Objects.Bound("clues"), by = Players.You)))

    // CR 701.16a, 608.2c: "those Clues" are the Clues of both investigations
    @Test
    fun bothInvestigationsCluesAreNamed() = scenario {
        alice.hand(hastyInquiry)
        alice.casts(hastyInquiry)
        playOut()
        expect { alice.battlefield.names shouldBe emptyList() }
    }

    // ---- What an object was as it last existed (CR 608.2h)

    private val censure = Cards.invent("Soi Sweep Censure", "{0}", "Sorcery", "Destroy target creature. If it was modified, you gain 1 life.")
    private val harness = Cards.invent("Soi Sweep Harness", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val mantle = Cards.invent("Soi Sweep Mantle", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")

    // CR 700.9, 608.2h: an equipped creature was modified, though nothing is attached to it once it is gone
    @Test
    fun anEquippedCreatureWasModified() = scenario {
        bob.battlefield(hauler, harness)
        attach(harness, hauler)
        alice.hand(censure)
        alice.casts(censure, target = hauler)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    // CR 700.9: an Aura modifies it only when the creature's own controller controls the Aura
    @Test
    fun anAuraItsControllerControlledModifiedIt() {
        scenario {
            bob.battlefield(hauler, mantle)
            attach(mantle, hauler)
            alice.hand(censure)
            alice.casts(censure, target = hauler)
            playOut()
            expect { alice.life shouldBe 21 }
        }
        scenario {
            alice.battlefield(mantle)
            bob.battlefield(hauler)
            attach(mantle, hauler)
            alice.hand(censure)
            alice.casts(censure, target = hauler)
            playOut()
            expect { alice.life shouldBe 20 }
        }
    }

    /** "Destroy target Aura. If it was attached to a creature, you gain 1 life. If it was attached to an opponent, you gain 2 life." */
    private val unravel = sorcery("Soi Sweep Unravel",
        Step.Do(Effect.Destroy(Objects.Target("Aura"))),
        Step.If(Condition.ObjectMatches(Objects.Target("Aura"), ObjectFilter.Attached(to = Objects.Each(ObjectFilter.Type(CardType.Creature)))),
            then = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(1))))),
        Step.If(Condition.ObjectMatches(Objects.Target("Aura"), ObjectFilter.Attached(toPlayers = Players.Each(PlayerFilter.Opponent))),
            then = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(2))))),
        targets = listOf(TargetSlot("Aura", TargetKind.Objects(ObjectFilter.Sub(Subtype("Aura"))), min = Value.Fixed(1), max = Value.Fixed(1))))
    private val hex = Cards.invent("Soi Sweep Hex", "{B}", "Enchantment — Aura Curse", """
        Enchant player
        When this Aura is put into a graveyard from the battlefield, each creature enchanted player controls gets -1/-1 until end of turn.
    """)

    // CR 608.2h: a destroyed Aura was attached to what it last enchanted, a creature or a player
    @Test
    fun aDestroyedAuraWasAttached() {
        scenario(players = 3) {
            bob.battlefield(hauler, mantle)
            attach(mantle, hauler)
            alice.hand(unravel)
            alice.casts(unravel, target = mantle)
            playOut()
            expect { alice.life shouldBe 21 }
        }
        scenario(players = 3) {
            alice.battlefield(hex)
            attach(hex, "carol")
            alice.hand(unravel)
            alice.casts(unravel, target = hex)
            playOut()
            expect { alice.life shouldBe 22 }
        }
    }

    // CR 113.7a, 603.10a, 608.2h: the Curse's own trigger still knows its player with three at the table
    @Test
    fun aCurseInTheGraveyardShrinksItsPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(hex)
        attach(hex, "carol")
        bob.battlefield(fenHeron)
        carol.battlefield(fenHeron, hauler)
        alice.hand(unravel)
        alice.casts(unravel, target = hex)
        playOut()
        expect {
            bob.battlefield.names shouldBe listOf(fenHeron)
            carol.battlefield.names shouldBe listOf(hauler)
        }
    }

    // ---- A colour among none (CR 106.5, 105.2)

    private val prism = Cards.invent("Soi Sweep Prism", "{2}", "Artifact", "{T}: Add one mana of any color among permanents you control.")
    private val gleam = Cards.invent("Soi Sweep Gleam", "{1}", "Artifact", "Whenever you tap a land for mana, add one mana of any color among permanents you control.")
    private val purge = Cards.invent("Soi Sweep Purge", "{0}", "Sorcery", "Choose a color of a card in your graveyard. Destroy all creatures of that color.")
    private val lull = Cards.invent("Soi Sweep Lull", "{G}{W}", "Instant", "You gain 1 life.")

    private fun Scenario.castable(name: String) = Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(name) }

    // CR 106.5: colourless permanents only: neither the mana ability nor the triggered one makes mana; with a white creature both do
    @Test
    fun noColorAmongPermanentsMakesNoMana() {
        scenario {
            alice.battlefield(prism, gleam, "Forest")
            alice.hand(lull)
            assertEquals(false, castable(lull))
        }
        scenario {
            alice.battlefield(prism, "Forest", hauler)
            alice.hand(lull)
            assertEquals(true, castable(lull))
        }
        scenario {
            alice.battlefield(gleam, "Forest", hauler)
            alice.hand(lull)
            assertEquals(true, castable(lull))
        }
    }

    // CR 608.2d, 105.2: no colour can be chosen, so no creature is of "that color", a colourless one neither
    @Test
    fun noColorChosenDestroysNothing() = scenario {
        alice.graveyard(lantern, "Forest")
        bob.battlefield(drudge, sentry)
        alice.hand(purge)
        alice.casts(purge)
        playOut()
        expect { bob.battlefield.names shouldBe listOf(drudge, sentry) }
    }

    // ---- "This way" is about the permanents as they were, any one of them (CR 109.2, 608.2i)

    private val corsair = Cards.invent("Soi Sweep Corsair", "{1}{U}", "Creature — Human Pirate", "", "2/2")
    private val sinkAll = Cards.invent("Soi Sweep Sink Them All", "{0}", "Sorcery", "Exile all creatures. If a Pirate was exiled this way, you gain 1 life.")
    private val mutiny = Cards.invent("Soi Sweep Mutiny", "{0}", "Sorcery", "Each player sacrifices a creature of their choice. If a Pirate was sacrificed this way, you gain 1 life.")
    private val offering = Cards.invent("Soi Sweep Offering", "{0}", "Sorcery", "Sacrifice two creatures. If a Pirate was sacrificed this way, you gain 1 life.")
    private val topThree = Cards.invent("Soi Sweep Top Three", "{0}", "Sorcery", "Exile the top three cards of your library. If a land card was exiled this way, you gain 1 life.")
    private val broadside = Cards.invent("Soi Sweep Broadside", "{0}", "Sorcery", "Destroy all creatures. You gain 1 life for each Pirate destroyed this way.")

    // CR 708.2a: a face-down Pirate card was no Pirate; a face-up one among others was
    @Test
    fun aPirateAmongAllExiledWasOneFaceUp() {
        listOf(true to 20, false to 21).forEach { (down, life) ->
            scenario(players = 3) {
                bob.battlefield(corsair, faceDown = down)
                carol.battlefield(hauler)
                alice.hand(sinkAll)
                alice.casts(sinkAll)
                playOut()
                expect {
                    bob.exile.names shouldBe listOf(corsair)
                    alice.life shouldBe life
                }
            }
        }
    }

    // CR 608.2c: "a Pirate": one player's was, whatever the others sacrificed; none was among other creatures
    @Test
    fun onePlayersSacrificedPirateIsEnough() {
        listOf(corsair to 21, drudge to 20).forEach { (carols, life) ->
            scenario(players = 3) {
                alice.battlefield(hauler)
                bob.battlefield(hauler)
                carol.battlefield(carols)
                alice.hand(mutiny)
                alice.casts(mutiny)
                playOut()
                expect { alice.life shouldBe life }
            }
        }
    }

    // CR 708.2a, 608.2i: two creatures sacrificed, one a Pirate: face up it was one, face down it wasn't
    @Test
    fun oneOfTwoSacrificedWasAPirateFaceUp() {
        listOf(true to 20, false to 21).forEach { (down, life) ->
            scenario {
                alice.battlefield(corsair, faceDown = down)
                alice.battlefield(hauler)
                alice.hand(offering)
                alice.casts(offering)
                playOut()
                expect {
                    alice.battlefield.names shouldBe emptyList()
                    alice.life shouldBe life
                }
            }
        }
    }

    // CR 608.2c: any one of the three cards, not all of them
    @Test
    fun oneLandCardAmongThreeIsEnough() = scenario {
        alice.library(hauler, "Forest", drudge, "Island")
        alice.hand(topThree)
        alice.casts(topThree)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    // CR 608.2c, 608.2h: only the Pirates of what was destroyed count
    @Test
    fun onlyThePiratesDestroyedCount() = scenario(players = 3) {
        alice.battlefield(hauler, corsair)
        bob.battlefield(drudge, corsair)
        carol.battlefield(fenHeron)
        alice.hand(broadside)
        alice.casts(broadside)
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // ---- "It" is the card or permanent just named, not the trigger's object (CR 608.2c, 109.2)

    private val pit = Cards.invent("Soi Sweep Pit Warden", "{B}", "Creature — Human", "When this creature enters, sacrifice another creature. You gain life equal to its power.", "1/1")
    private val gleaner = Cards.invent("Soi Sweep Bog Gleaner", "{B}", "Creature — Zombie", "When this creature enters, mill a card. If it's a Zombie card, you gain 3 life.", "1/1")
    private val recruiter = Cards.invent("Soi Sweep Recruiter", "{W}", "Creature — Human",
        "When this creature enters, search your library for a creature card, reveal it, put it into your hand, then shuffle. If it's a Zombie card, you gain 3 life.", "1/1")
    private val seer = Cards.invent("Soi Sweep Seer", "{U}", "Creature — Human", "When this creature enters, draw a card and reveal it. If it's a Zombie card, you gain 3 life.", "1/1")

    @Test
    fun theSacrificedCreaturesPowerCounts() = scenario {
        alice.battlefield("Swamp", hauler)
        alice.hand(pit)
        alice.casts(pit)
        playOut()
        expect {
            alice.graveyard.names shouldBe listOf(hauler)
            alice.life shouldBe 22
        }
    }

    // The Gleaner, a Zombie itself, looks at the card milled
    @Test
    fun theMilledCardIsAsked() {
        listOf(drudge to 23, hauler to 20).forEach { (top, life) ->
            scenario {
                alice.battlefield("Swamp")
                alice.hand(gleaner)
                alice.library(top, "Forest")
                alice.casts(gleaner)
                playOut()
                expect { alice.life shouldBe life }
            }
        }
    }

    @Test
    fun theFoundCardIsAsked() {
        listOf(drudge to 23, hauler to 20).forEach { (only, life) ->
            scenario {
                alice.battlefield("Plains")
                alice.hand(recruiter)
                alice.library("Forest", only, "Forest")
                alice.casts(recruiter)
                playOut(only)
                expect {
                    alice.hand.names shouldBe listOf(only)
                    alice.life shouldBe life
                }
            }
        }
    }

    @Test
    fun theDrawnCardIsAsked() = scenario {
        alice.battlefield("Island")
        alice.hand(seer)
        alice.library(drudge, "Forest")
        alice.casts(seer)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // ---- A cost paid is known to a copy too (CR 707.10, 702.35a)

    private val rant = Cards.invent("Soi Sweep Rant", "{3}{R}", "Instant", "You gain 1 life. If this spell's madness cost was paid, you gain 5 life instead.\nMadness {0}")
    private val echo = Cards.invent("Soi Sweep Echo", "{0}", "Instant", "Copy target instant spell you control.")
    private val rummager = Cards.invent("Soi Sweep Rummager", "{1}", "Artifact", "Discard a card: You lose 1 life.")

    @Test
    fun aCopyOfASpellCastForMadnessKnowsIt() = scenario {
        alice.battlefield(rummager)
        alice.hand(rant, echo)
        alice.activates(rummager, choosing = listOf(rant))
        resolveAll()
        may(true)
        alice.casts(echo, target = rant)
        playOut()
        // -1, then 5 for the copy and 5 for the spell
        expect { alice.life shouldBe 29 }
    }
}
