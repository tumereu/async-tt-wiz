package arcanum.engine.sets.m15

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** M15's sweep: the siblings of its engine and parser fixes, played. The cards are invented, with wording of real cards. */
class M15SweepScenariosTest {
    private val ox = Cards.invent("Loamfield Ox", "{2}{G}", "Creature — Ox", "", "2/4")
    private val slay = Cards.invent("Gravelpit End", "{B}", "Instant", "Destroy target creature.")

    // ---- An ability of a keyword named by its quality is only that one (CR 702.14a, 702.16a, 702.11d)

    private val fenwader = Cards.invent("Reedmarsh Wader", "{1}{B}", "Creature — Salamander", "Swampwalk", "2/2")
    private val tidewader = Cards.invent("Shoalreef Wader", "{1}{U}", "Creature — Salamander", "Islandwalk", "2/2")
    private val kestrel = Cards.invent("Bluffside Kestrel", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val redShy = Cards.invent("Ashwary Sentry", "{1}{W}", "Creature — Human Knight", "Protection from red", "2/2")
    private val blackShy = Cards.invent("Gloomwary Sentry", "{1}{W}", "Creature — Human Knight", "Protection from black", "2/2")
    private val allShy = Cards.invent("Huewary Sentry", "{1}{W}", "Creature — Human Knight", "Protection from each color", "2/2")
    private val chooser = Cards.invent("Oathwary Sentry", "{1}{W}", "Creature — Human Knight", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """.trimIndent(), "2/2")

    /** What the ability of [artifact], which is colorless, may target of everything on the battlefield. */
    private fun Scenario.legal(artifact: String): Set<String?> {
        alice.activates(artifact)
        return decision<Decision.Targets>().options.map { state.objOrThrow((it as TargetRef.Object).id).definition.faces.first().name }.toSet()
    }

    // CR 702.14a: an ability that finds flying or islandwalk doesn't find swampwalk
    @Test
    fun flyingOrIslandwalkIsNotSwampwalk() = scenario {
        val hook = Cards.invent("Harpooner's Hook", "{2}", "Artifact", "{T}: Tap target creature with flying or islandwalk.")
        alice.battlefield(hook, ox)
        bob.battlefield(fenwader, tidewader, kestrel)
        assertEquals(setOf<String?>(tidewader, kestrel), legal(hook))
    }

    // CR 702.16a, 702.16h: another protection isn't it; one of the five of "protection from each color" is, and that from the chosen color when it is black
    @Test
    fun protectionFromBlackIsNotProtectionFromRed() = scenario(players = 3) {
        val lens = Cards.invent("Umbral Lens", "{2}", "Artifact", "{T}: Tap target creature without protection from black.")
        alice.battlefield(lens, ox, "Plains", "Plains")
        alice.hand(chooser)
        bob.battlefield(redShy, blackShy)
        carol.battlefield(allShy)
        alice.casts(chooser)
        resolveAll()
        answer(Answer.ColorChoice(Color.Black))
        assertEquals(setOf<String?>(ox, redShy), legal(lens))
    }

    // CR 702.14a: the condition asks for islandwalk alone
    @Test
    fun aConditionOnIslandwalkIsNotMetBySwampwalk() {
        val shell = Cards.invent("Barnacled Mantle", "{1}{U}", "Enchantment — Aura", """
            Enchant creature
            As long as enchanted creature has islandwalk, it gets +2/+2.
        """.trimIndent())
        for ((wader, power) in listOf(fenwader to 2, tidewader to 4)) scenario {
            alice.battlefield(wader, shell)
            attach(shell, wader)
            expect { wader.power shouldBe power }
        }
    }

    // CR 702.16a, 702.11d: a protection, or a hexproof from a quality, of another color doesn't meet the condition
    @Test
    fun aConditionOnAProtectionAsksForItsQuality() {
        for ((i, case) in listOf("Protection from red" to 2, "Protection from black" to 3, "Protection from each color" to 3).withIndex()) scenario {
            val zealot = Cards.invent("Tenet Zealot ${"ABC"[i]}", "{1}{W}", "Creature — Human", "${case.first}\nAs long as this creature has protection from black, it gets +1/+1.", "2/2")
            alice.battlefield(zealot)
            assertEquals(case.second, view()[card(zealot)]!!.characteristics!!.power, case.first)
        }
    }

    private val informer = Cards.invent("Pewter Informer", "{2}", "Artifact Creature — Construct",
        "Sacrifice this creature: Target creature loses protection from black until end of turn.", "1/1")

    private fun Scenario.protections(name: String): List<Color> = view()[card(name)]!!.characteristics!!.keywords.filterIsInstance<Keyword.Protection>()
        .map { ((it.from as ObjectFilter.OfColor).color as ColorRef.Literal).color }

    // CR 702.16h, 604.3: granted by a static ability, and by the effect that creates a token
    @Test
    fun grantedProtectionFromEachColorIsFiveAbilities() = scenario(players = 3) {
        val banner = Cards.invent("Banner of Many Hues", "{3}", "Artifact", "Creatures you control have protection from each color.")
        val summons = Cards.invent("Huebound Summons", "{W}", "Sorcery", "Create a 1/1 white Spirit creature token with protection from each color.")
        bob.battlefield(banner, ox)
        alice.battlefield(informer, informer)
        alice.hand(summons)
        alice.castsWithoutCosts(summons)
        resolveAll()
        alice.activates(informer, target = ox)
        resolveAll()
        assertEquals(Color.all - Color.Black, protections(ox))
        alice.activates(informer, target = "Spirit Token")
        resolveAll()
        assertEquals(Color.all - Color.Black, protections("Spirit Token"))
    }

    // ---- Several players choose in turn order, whoever is named or moved first (CR 101.4)

    // CR 101.4, 401.4, 614.6: each owner arranges what a replacement puts into their library, Bob, whose turn it is, first
    @Test
    fun ownersArrangeReplacedMovesInTurnOrder() = scenario(players = 3) {
        val flood = Cards.invent("Leveling Torrent", "{3}{U}", "Sorcery", "Destroy all creatures.")
        turn(number = 2, active = bob)
        alice.battlefield(ox, kestrel)
        bob.battlefield(redShy, blackShy)
        carol.battlefield(fenwader, tidewader)
        // "If a creature would die, put it on the bottom of its owner's library instead."
        effect(alice, Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Type(CardType.Creature), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = -1)))))
        bob.hand(flood)
        bob.castsWithoutCosts(flood)
        while (pending == null) allPass()
        val asked = mutableListOf<PlayerId>()
        while (pending is Decision.ChooseObjects) {
            val d = decision<Decision.ChooseObjects>()
            asked += d.player
            answer(Answer.Objects(d.options.reversed()))
        }
        assertNull(pending)
        assertEquals(listOf(bob.id, carol.id, alice.id), asked)
    }

    // CR 101.4: the players targeted choose in turn order, not in the order they were targeted
    @Test
    fun targetedPlayersChooseInTurnOrder() = scenario(players = 3) {
        val gossip = Cards.invent("Alehouse Gossip", "{1}{B}", "Creature — Human", "When this creature enters, any number of target players each discard a card.", "1/1")
        listOf(alice, bob, carol).forEach { it.hand("Island", "Swamp") }
        alice.hand(gossip)
        alice.castsWithoutCosts(gossip)
        allPass()
        answer(Answer.Targets(listOf(carol, bob, alice).map { TargetRef.Player(it.id) }))
        val asked = mutableListOf<PlayerId>()
        while (pending == null && state.stack.isNotEmpty()) allPass()
        while (pending is Decision.ChooseObjects) {
            val d = decision<Decision.ChooseObjects>()
            asked += d.player
            answer(Answer.Objects(d.options.take(1)))
        }
        assertEquals(listOf(alice.id, bob.id, carol.id), asked)
    }

    // ---- Put onto the battlefield attached to what isn't there (CR 301.5e, 303.4i)

    // CR 301.5e, 303.4i: with no creature chosen the Equipment token is created unattached, and the Aura token isn't created
    @Test
    fun anEquipmentTokenForNoCreatureIsCreatedUnattached() {
        // "Create a colorless Equipment artifact token named Rock … attached to up to one target creature you control."
        val rock = Cards.definition(Cards.invent("Plain Smithing", "{R}", "Sorcery",
            "Create a colorless Equipment artifact token named Rock with \"Equipped creature gets +1/+1\" and equip {1}.")).faces.single()
        val spell = rock.abilities.single() as Ability.Spell
        val create = (spell.instructions.steps.single() as Step.Do).effect as Effect.CreateToken
        val upToOne = TargetSlot("creature", TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), min = Value.Fixed(0), max = Value.Fixed(1))
        val attached = Instructions(targets = listOf(upToOne), steps = listOf(Step.Do(create.copy(attachedTo = Recipients(objects = Objects.Target("creature"))))))
        val forge = Cards.define("Hasty Smithing",
            CardDefinition(Layout.Normal, listOf(rock.copy(name = "Hasty Smithing", abilities = listOf(spell.copy(instructions = attached))))))
        val casting = Cards.invent("Hasty Casting", "{R}", "Sorcery", "Create a Royal Role token attached to up to one target creature you control.")
        for (chosen in listOf(true, false)) scenario {
            alice.battlefield(ox)
            alice.hand(forge, casting)
            for (spell in listOf(forge, casting)) {
                alice.castsWithoutCosts(spell, targets = if (chosen) listOf(ox) else emptyList())
                playOut()
            }
            assertEquals(1, tokens("Rock").size)
            assertEquals(if (chosen) TargetRef.Object(card(ox)) else null, state.objOrThrow(tokens("Rock").single()).attachedTo)
            assertEquals(if (chosen) 1 else 0, tokens("Royal").size + tokens("Royal Role").size)
        }
    }

    // CR 301.5e, 702.26b: the Equipment card enters unattached when the creature it was to be attached to has phased out; it isn't attached to itself
    @Test
    fun anEquipmentCardForAPhasedOutCreatureEntersUnattached() {
        val fade = Cards.invent("Slip Past Dawn", "{U}", "Instant", "Target creature phases out.")
        val squire = Cards.invent("Attic Squire", "{1}{W}", "Creature — Human", "When this creature enters, return target Equipment card from your graveyard to the battlefield attached to this creature.", "1/1")
        val beetle = Cards.invent("Rivet Beetle", "{2}", "Artifact Creature — Equipment Insect", "Equipped creature gets +1/+1.\nReconfigure {2}", "2/2")
        for (faded in listOf(true, false)) scenario {
            alice.graveyard(beetle)
            alice.hand(squire, fade)
            alice.castsWithoutCosts(squire)
            allPass()
            playOutTarget(beetle)
            if (faded) alice.castsWithoutCosts(fade, target = squire)
            playOut()
            expect { beetle.zone shouldBe Zone.Battlefield }
            assertEquals(if (faded) null else TargetRef.Object(card(squire)), state.objOrThrow(card(beetle)).attachedTo)
        }
    }

    private fun Scenario.playOutTarget(name: String) {
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(name))))
    }

    // ---- A creature token entering (CR 603.6a, 111.1)

    private val calling = Cards.invent("Hollowhorn Calling", "{1}{G}", "Sorcery", "Create a 2/2 green Bear creature token.")
    private val shrine = Cards.invent("Hollowhorn Shrine", "{1}{G}", "Enchantment", "Whenever a creature enters, you gain 1 life.")

    // CR 603.6a, 603.2: silent for the opponents' abilities alone, a token's entering as a card's
    @Test
    fun aTokenEntersSilentlyForOpponentsOnly() = scenario(players = 3) {
        val warden = Cards.invent("Warden of Still Doors", "{3}{W}", "Creature — Spirit",
            "Permanents entering don't cause abilities of permanents your opponents control to trigger.", "2/5")
        alice.battlefield(shrine)
        bob.battlefield(warden, shrine)
        carol.battlefield(shrine)
        carol.hand(calling)
        turn(number = 3, active = carol)
        carol.castsWithoutCosts(calling)
        resolveAll()
        expect { alice.life shouldBe 20; bob.life shouldBe 21; carol.life shouldBe 20 }
    }

    // CR 603.2d: "a permanent entering" is a token too
    @Test
    fun aTokenEnteringTriggersAnAdditionalTime() = scenario {
        val echo = Cards.invent("Echoing Doorframe", "{4}", "Artifact",
            "If a permanent entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.")
        alice.battlefield(echo, shrine)
        bob.battlefield(shrine)
        alice.hand(calling)
        alice.castsWithoutCosts(calling)
        resolveAll()
        expect { alice.life shouldBe 22; bob.life shouldBe 21 }
    }

    // CR 603.6a, 603.7: a delayed trigger on a creature entering is silenced for a token too
    @Test
    fun aDelayedTriggerIsSilentForAToken() {
        val hush = Cards.invent("Hushfeather Wisp", "{2}{W}", "Creature — Bird", "Creatures entering don't cause abilities to trigger.", "2/1")
        val vigil = Cards.invent("Vigil of Footfalls", "{W}", "Instant", "Whenever a creature enters this turn, you gain 2 life.")
        for (silent in listOf(true, false)) scenario {
            if (silent) bob.battlefield(hush)
            alice.hand(vigil, calling)
            alice.castsWithoutCosts(vigil)
            resolveAll()
            alice.castsWithoutCosts(calling)
            resolveAll()
            expect { alice.life shouldBe if (silent) 20 else 22 }
        }
    }

    // ---- X of the spell in its abilities (CR 107.3i, 107.3m)

    /** A creature with [text] cast for X = 3, [others] in hand beside it. */
    private fun Scenario.cast(name: String, text: String, vararg others: String): String {
        val card = Cards.invent(name, "{X}{W}", "Creature — Human Soldier", text, "1/1")
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(card, *others)
        alice.casts(card, x = 3)
        return card
    }

    // CR 107.3i, 607.2: its X with a condition, with another event, and for a choice
    @Test
    fun theCastTriggersXWhateverItsForm() {
        for ((i, text) in listOf(
            "When you cast this spell, if X is 3 or more, you gain X life.",
            "When you cast or cycle this card, you gain X life.",
            "When you cast this spell, you may gain X life.",
        ).withIndex()) scenario {
            cast("Muster Captain ${"ABC"[i]}", text)
            playOut()
            assertEquals(23, state.player(alice.id).life, text)
        }
    }

    // CR 107.3m: an enters trigger that is worded with another event is still one
    @Test
    fun theEntersTriggersXWithAnotherEvent() = scenario {
        val card = cast("Muster Herald", "When this creature enters or dies, you gain X life.", slay)
        playOut()
        expect { alice.life shouldBe 23 }
        alice.castsWithoutCosts(slay, target = card)
        playOut()
        expect { alice.life shouldBe 26 }
    }

    // CR 603.7c, 608.2h: the delayed trigger of a cast trigger keeps the spell's X, the spell long gone
    @Test
    fun aDelayedTriggerKeepsTheSpellsX() = scenario {
        val card = cast("Muster Sergeant", "When you cast this spell, create X 1/1 white Soldier creature tokens at the beginning of the next end step.", slay)
        playOut()
        alice.castsWithoutCosts(slay, target = card)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(3, tokens("Soldier Token").size)
    }

    // CR 707.10, 608.3f, 107.3m: the token a copy of the permanent spell becomes: its enters trigger reads the copied X
    @Test
    fun aCopiedSpellsTokenReadsTheCopiedX() = scenario {
        val mirror = Cards.invent("Doubled Muster", "{U}{U}", "Instant", "Copy target creature spell you control.")
        val card = cast("Muster Marshal", "When this creature enters, you gain X life.", mirror)
        alice.castsWithoutCosts(mirror, target = card)
        playOut()
        expect { alice.life shouldBe 26 }
    }

    // CR 608.2h, 107.3a: X of an ability that triggers on a spell with {X} in its cost is that spell's X, countered in response or not
    @Test
    fun theXOfAnotherSpellWithX() {
        val seeder = Cards.invent("Bramblecrown Seeder", "{1}{G}", "Creature — Elf Druid",
            "Whenever you cast a spell with {X} in its mana cost, create a 0/0 green Hydra creature token, then put X +1/+1 counters on it.", "1/1")
        val quash = Cards.invent("Bramblecrown Refusal", "{U}{U}", "Instant", "Counter target spell.")
        for (countered in listOf(false, true)) scenario {
            alice.battlefield(seeder)
            bob.hand(quash)
            val card = cast("Muster Recruit", "Vigilance")
            if (countered) {
                alice.passes()
                bob.castsWithoutCosts(quash, target = card)
            }
            playOut()
            assertEquals(3, tokens("Hydra Token").singleOrNull()?.let { view()[it]?.characteristics?.power })
        }
    }
}
