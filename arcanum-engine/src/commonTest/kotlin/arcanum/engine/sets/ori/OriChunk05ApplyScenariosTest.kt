package arcanum.engine.sets.ori

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse

/** Magic Origins chunk 05: effects until end of turn or for as long as something holds, whose timing or combination no earlier scenario plays. */
class OriChunk05ApplyScenariosTest {
    private val seraph = Cards.invent("Rampart Seraph", "{4}{W}{W}", "Creature — Angel",
        "Flying\nWhen this creature enters, another target permanent gains indestructible for as long as you control this creature.", "5/5")
    private val sepulcher = Cards.invent("Seraph's Sepulcher", "{3}", "Artifact",
        "Whenever a creature you control enters, you may have this artifact become a 3/3 white Angel artifact creature with flying until end of turn.")
    private val invoker = Cards.invent("Blight Invoker", "{3}{B}", "Creature — Human Wizard",
        "Whenever you cast an enchantment spell, you may have target creature get -2/-2 until end of turn.", "2/3")
    private val haze = Cards.invent("Veiling Haze", "{W}", "Instant",
        "Target creature gets +1/+1 until end of turn. Prevent all damage that would be dealt to it this turn. If it's renowned, untap it.")
    private val slaughter = Cards.invent("Gloomleaf Slaughter", "{2}{B}{B}", "Sorcery", "Non-Elf creatures get -2/-2 until end of turn.")
    private val spearhead = Cards.invent("Goblin Spearhead", "{1}{R}", "Creature — Goblin Warrior",
        "Protection from blue\nWhenever this creature attacks, it gets +2/+0 until end of turn for each other attacking Goblin.", "1/2")
    private val moonbeam = Cards.invent("Consecrated Moonbeam", "{1}{W}", "Instant",
        "Until end of turn, if a creature would enter and it wasn't cast, exile it instead.\nDraw a card.")
    private val bulwark = Cards.invent("Phantom Bulwark", "{3}{U}", "Creature — Illusion Wall",
        "Flash\nDefender\nWhen this creature enters, target attacking creature gets -4/-0 until end of turn.", "0/4")
    private val tremor = Cards.invent("Tremor Elemental", "{3}{R}{R}", "Creature — Elemental",
        "When this creature enters, creatures without flying can't block this turn.", "4/4")
    private val alpha = Cards.invent("Duskwald Alpha", "{3}{G}", "Creature — Wolf",
        "Whenever a creature you control becomes blocked, it gets +1/+1 until end of turn.\n{1}{G}: Target creature you control gains trample until end of turn.", "3/2")
    private val snare = Cards.invent("Bramble Snare", "{2}{G}", "Instant",
        "Prevent all combat damage that would be dealt this turn by creatures with power 4 or less.")
    private val impulses = Cards.invent("Feral Impulses", "{3}{G}", "Sorcery",
        "Target creature you control gets +2/+2 until end of turn. It fights target creature an opponent controls.")
    private val adept = Cards.invent("Mindbreaker Adept", "{3}{U}{U}", "Creature — Human Wizard",
        "Whenever a creature an opponent controls becomes the target of a spell or ability you control, " +
            "gain control of that creature for as long as you control this creature.", "2/3")

    private val boar = Cards.invent("Bramble Boar O5", "{1}{G}", "Creature — Boar", "", "2/2")
    private val heron = Cards.invent("Lake Heron O5", "{1}{U}", "Creature — Bird", "Flying", "1/1")
    private val giant = Cards.invent("Hill Giant O5", "{3}{R}", "Creature — Giant", "", "3/3")
    private val colossus = Cards.invent("Stone Colossus O5", "{4}{R}", "Creature — Giant", "", "5/5")
    private val imp = Cards.invent("Attic Imp O5", "{B}", "Creature — Imp", "", "1/1")
    private val elf = Cards.invent("Glade Elf O5", "{G}", "Creature — Elf", "", "1/1")
    private val shifter = Cards.invent("Pale Shifter O5", "{1}{U}", "Creature — Shapeshifter", "Changeling", "2/2")
    private val torch = Cards.invent("Torch Goblin O5", "{R}", "Creature — Goblin", "", "1/1")
    private val drum = Cards.invent("Drum Goblin O5", "{R}", "Creature — Goblin", "", "1/1")
    private val lurker = Cards.invent("Reed Lurker O5", "{1}{G}", "Creature — Frog", "Flash", "2/2")
    private val squire = Cards.invent("Oath Squire O5", "{1}{W}", "Creature — Human Knight", "Renown 1", "2/2")
    private val banner = Cards.invent("Plain Banner O5", "{W}", "Enchantment", "You have no maximum hand size.")
    private val smite = Cards.invent("Swift Smite O5", "{B}", "Instant", "Destroy target creature.")
    private val purge = Cards.invent("Foe Purge O5", "{B}", "Instant", "Destroy target creature an opponent controls.")
    private val blast = Cards.invent("Great Blast O5", "{R}", "Instant", "Great Blast O5 deals 5 damage to target creature.")
    private val growth = Cards.invent("Sudden Growth O5", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val recede = Cards.invent("Recede O5", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val borrow = Cards.invent("Brief Borrowing O5", "{U}", "Instant", "Gain control of target creature until end of turn.")
    private val daze = Cards.invent("Daze Touch O5", "{U}", "Instant", "Tap target creature.")
    private val levy = Cards.invent("Quick Levy O5", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val echo = Cards.invent("Twin Echo O5", "{U}", "Instant", "Copy target creature spell you control.")
    private val recall = Cards.invent("Grave Recall O5", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Swamp" }) }

    // CR 611.2b, 702.12b: another player's permanent too; once another player controls the source, even for a turn, it's over for good
    @Test
    fun seraphsProtectionEndsForGoodWhenAnotherPlayerTakesIt() = scenario(players = 3) {
        libraries()
        alice.battlefield(*Array(6) { "Plains" })
        alice.hand(seraph)
        bob.battlefield(boar, "Swamp")
        bob.hand(smite)
        carol.battlefield("Island")
        carol.hand(borrow)
        alice.casts(seraph)
        resolveAll()
        assertFalse(target(seraph) in decision<Decision.Targets>().options, "\"Another\" permanent")
        targets(boar)
        resolveAll()
        expect { boar hasKeyword Keyword.Indestructible.kind }
        alice.passes()
        bob.casts(smite, target = boar)
        resolveAll()
        expect { boar.zone shouldBe Zone.Battlefield }
        alice.passes()
        bob.passes()
        carol.casts(borrow, target = seraph)
        resolveAll()
        expect {
            seraph.controller shouldBe carol.id
            boar lacksKeyword Keyword.Indestructible.kind
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            seraph.controller shouldBe alice.id
            boar lacksKeyword Keyword.Indestructible.kind
        }
    }

    // CR 205.1b, 608.2d, 302.6: it's an artifact still, and may attack if it has been there since the turn began; only until end of turn
    @Test
    fun sepulcherMayBecomeAnAngelForTheTurn() = scenario {
        libraries()
        alice.battlefield(sepulcher, "Forest", "Forest", "Swamp")
        alice.hand(boar, imp)
        alice.casts(imp)
        resolveAll()
        may(false)
        expect { sepulcher.types shouldBe listOf(CardType.Artifact) }
        alice.casts(boar)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            sepulcher.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            sepulcher.power shouldBe 3
            sepulcher.toughness shouldBe 3
            sepulcher.colors shouldBe listOf(Color.White)
            sepulcher hasKeyword Keyword.Flying.kind
        }
        hits(sepulcher)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            sepulcher.types shouldBe listOf(CardType.Artifact)
            sepulcher.colors shouldBe emptyList()
        }
    }

    // CR 601.2i, 603.3d, 608.2d: resolves before the enchantment does, and may be declined with its target chosen
    @Test
    fun invokerShrinksBeforeTheEnchantmentResolves() = scenario {
        alice.battlefield(invoker, "Plains", "Plains")
        alice.hand(banner, banner)
        bob.battlefield(boar)
        alice.casts(banner)
        targets(boar)
        resolve()
        may(false)
        resolveAll()
        expect { boar.toughness shouldBe 2 }
        alice.casts(banner)
        targets(boar)
        resolve()
        may(true)
        expect {
            bob.graveyard has boar
            stack.size shouldBe 1
        }
    }

    // CR 702.112b, 615.1a: untaps only a renowned creature; damage to the target is prevented for the rest of the turn
    @Test
    fun hazeUntapsOnlyARenownedCreature() = scenario {
        alice.battlefield(squire, boar, "Plains", "Plains")
        alice.hand(haze, haze)
        bob.battlefield("Mountain")
        bob.hand(blast)
        hits(squire, boar)
        expect {
            bob.life shouldBe 16
            squire.power shouldBe 3
            squire.tapped shouldBe true
        }
        alice.casts(haze, target = squire)
        resolveAll()
        alice.casts(haze, target = boar)
        resolveAll()
        expect {
            squire.tapped shouldBe false
            squire.power shouldBe 4
            boar.tapped shouldBe true
            boar.power shouldBe 3
        }
        alice.passes()
        bob.casts(blast, target = squire)
        resolveAll()
        expect { squire.zone shouldBe Zone.Battlefield }
    }

    // CR 611.2c, 702.73a: every player's creatures there as it resolves but Elves, a changeling being one; none that comes later
    @Test
    fun slaughterSparesElvesAndLaterCreatures() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Swamp" })
        alice.hand(slaughter, imp)
        bob.battlefield(boar, elf)
        carol.battlefield(giant, shifter)
        alice.casts(slaughter)
        resolveAll()
        alice.casts(imp)
        resolveAll()
        expect {
            boar.zone shouldBe Zone.Graveyard
            elf.toughness shouldBe 1
            giant.power shouldBe 1
            giant.toughness shouldBe 1
            shifter.toughness shouldBe 2
            imp.toughness shouldBe 1
        }
    }

    // CR 608.2h: counted once, as the ability resolves; 702.16b, 702.16f: nothing blue targets or blocks it
    @Test
    fun spearheadCountsOtherGoblinsOnceAndBlueCantStopIt() = scenario {
        alice.battlefield(spearhead, torch, drum, boar)
        bob.battlefield(heron, giant, "Swamp", "Island")
        bob.hand(smite, recede)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(spearhead, torch, drum, boar)
        resolveAll()
        expect {
            spearhead.power shouldBe 5
            spearhead.toughness shouldBe 2
        }
        alice.passes()
        bob.casts(smite, target = drum, paying = listOf("Swamp"))
        resolveAll()
        expect {
            alice.graveyard has drum
            spearhead.power shouldBe 5
        }
        allPass()
        assertFails { bob.blocks(heron to spearhead) }
        bob.blocks(giant to boar)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 14 }
        alice.passes()
        assertFails { bob.casts(recede, target = spearhead) }
    }

    // CR 614.1a, 614.6, 111.1, 514.2: any player's creature that wasn't cast, tokens too, until the turn ends
    @Test
    fun moonbeamExilesUncastCreaturesAndTokens() = scenario(players = 3) {
        libraries()
        alice.battlefield("Plains", "Plains", "Swamp", "Forest", "Forest")
        alice.graveyard(giant)
        alice.hand(moonbeam, recall, boar)
        bob.battlefield("Plains")
        bob.hand(levy, levy)
        alice.casts(moonbeam, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        expect { alice.hand has "Swamp" }
        alice.casts(recall, target = giant)
        resolveAll()
        alice.casts(boar)
        resolveAll()
        alice.passes()
        bob.casts(levy)
        resolveAll()
        expect {
            alice.exile has giant
            alice.battlefield has boar
            bob.battlefield lacks "Soldier Token"
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(levy)
        resolveAll()
        expect { bob.battlefield has "Soldier Token" }
    }

    // CR 707.10, 111.13, 701.7b: a copy of a creature spell wasn't cast, so the token it would become is exiled; the spell itself was
    @Test
    fun moonbeamExilesTheCopyOfACreatureSpell() = scenario {
        libraries()
        alice.battlefield("Plains", "Plains", "Island", "Forest", "Forest")
        alice.hand(moonbeam, boar, echo)
        alice.casts(moonbeam, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        alice.casts(boar)
        alice.casts(echo, target = boar)
        resolveAll()
        assertEquals(1, alice.battlefield.names.count { it == boar })
        expect { stack.isEmpty() }
    }

    // CR 702.8a, 508.1k, 107.1b, 510.1a: flashed in once attackers are declared; a power below 0 deals no damage; it can then block
    @Test
    fun bulwarkShrinksAnAttackerAndBlocksAnother() = scenario {
        alice.battlefield(giant, boar, heron)
        bob.battlefield(*Array(4) { "Island" })
        bob.hand(bulwark)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, boar)
        alice.passes()
        bob.casts(bulwark)
        resolveAll()
        assertFalse(target(heron) in decision<Decision.Targets>().options, "It isn't attacking")
        targets(giant)
        resolveAll()
        expect {
            giant.power shouldBe -1
            giant.toughness shouldBe 3
        }
        allPass()
        bob.blocks(bulwark to boar)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 20
            bulwark.zone shouldBe Zone.Battlefield
        }
    }

    // CR 611.2c: a rule for the turn, so a creature that enters after the ability resolved can't block either; one with flying can
    @Test
    fun tremorStopsLaterCreaturesFromBlockingToo() = scenario {
        alice.battlefield(giant, *Array(5) { "Mountain" })
        alice.hand(tremor)
        bob.battlefield(boar, heron, "Forest", "Forest")
        bob.hand(lurker)
        alice.casts(tremor)
        resolveAll()
        alice.passes()
        bob.casts(lurker)
        resolveAll()
        expect { lurker.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant)
        allPass()
        assertFails { bob.blocks(boar to giant) }
        assertFails { bob.blocks(lurker to giant) }
        bob.blocks(heron to giant)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 20
            bob.graveyard has heron
        }
    }

    // CR 509.3c: once for a creature two others block, for that creature only
    @Test
    fun alphaPumpsTheBlockedCreatureOnce() = scenario {
        alice.battlefield(alpha, boar, heron, "Forest", "Forest")
        bob.battlefield(giant, imp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(alpha, boar, heron)
        allPass()
        bob.blocks(giant to boar, imp to boar)
        resolveAll()
        expect {
            boar.power shouldBe 3
            boar.toughness shouldBe 3
            alpha.power shouldBe 3
            heron.power shouldBe 1
        }
        alice.activates(alpha, target = boar)
        resolveAll()
        expect { boar hasKeyword Keyword.Trample.kind }
    }

    // CR 615.3, 608.2h: the source's power is read as the damage would be dealt, so one grown afterwards deals its damage
    @Test
    fun snareReadsPowerAsDamageIsDealt() = scenario {
        alice.battlefield(giant, boar, colossus, "Forest")
        alice.hand(growth)
        bob.battlefield("Forest", "Forest", "Forest")
        bob.hand(snare)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, boar, colossus)
        alice.passes()
        bob.casts(snare)
        resolveAll()
        alice.casts(growth, target = giant)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        // the Colossus's 5 and the grown Giant's 6, not the Boar's 2
        expect { bob.life shouldBe 9 }
    }

    // CR 701.14a, 701.14b, 608.2b: it fights with its new power; with the other target gone it still grows, but nothing fights
    @Test
    fun impulsesGrowsThenFights() = scenario {
        alice.battlefield(boar, *Array(8) { "Forest" })
        alice.hand(impulses, impulses)
        bob.battlefield(giant, colossus, "Island")
        bob.hand(recede)
        alice.casts(impulses, targets = listOf(boar, giant))
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Graveyard
            boar.zone shouldBe Zone.Battlefield
            boar.power shouldBe 4
        }
        alice.casts(impulses, targets = listOf(boar, colossus))
        alice.passes()
        bob.casts(recede, target = colossus)
        resolveAll()
        expect {
            bob.hand has colossus
            boar.power shouldBe 6
            boar.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.2e, 611.2b: any opponent's creature, before the spell that targeted it resolves; back to its owner once the Adept is gone
    @Test
    fun adeptTakesATargetedCreatureWhileItStays() = scenario(players = 3) {
        alice.battlefield(adept, "Island")
        alice.hand(daze)
        bob.battlefield("Swamp")
        bob.hand(smite)
        carol.battlefield(giant)
        alice.casts(daze, target = giant)
        resolve()
        expect {
            giant.controller shouldBe alice.id
            giant.tapped shouldBe false
            stack.size shouldBe 1
        }
        resolveAll()
        expect { giant.tapped shouldBe true }
        alice.passes()
        bob.casts(smite, target = adept)
        resolveAll()
        expect {
            adept.zone shouldBe Zone.Graveyard
            giant.controller shouldBe carol.id
        }
    }

    // CR 608.2b: once you control it, it's no longer a creature an opponent controls, so the spell does nothing to it
    @Test
    fun adeptMakesAnOpponentsCreatureAnIllegalTarget() = scenario {
        alice.battlefield(adept, "Swamp")
        alice.hand(purge)
        bob.battlefield(giant)
        alice.casts(purge, target = giant)
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Battlefield
            giant.controller shouldBe alice.id
        }
    }

    // CR 611.2b: gone before its ability resolves, it takes nothing; an opponent's spell and your own creature don't trigger it
    @Test
    fun adeptTakesNothingOnceItIsGone() = scenario {
        alice.battlefield(adept, boar, "Island", "Island")
        alice.hand(daze, daze)
        bob.battlefield(giant, "Swamp", "Island")
        bob.hand(smite, daze)
        alice.casts(daze, target = boar)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.passes()
        bob.casts(daze, target = giant)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.casts(daze, target = giant)
        expect { stack.size shouldBe 2 }
        alice.passes()
        bob.casts(smite, target = adept)
        resolveAll()
        expect {
            alice.graveyard has adept
            giant.controller shouldBe bob.id
        }
    }
}
