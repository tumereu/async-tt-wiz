package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.KeywordActionKind
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 58, played: a land that can't enter the battlefield (CR 116.2a, 101.2), excess damage beside another
 * creature's deathtouch (702.2c, 120.10), blighting with no creature (701.68d), trample over planeswalkers "as though it weren't blocked" (510.1c, 702.19c),
 * counters counted for the permanent as it will exist (614.12), overload in a spliced text's "When you do" trigger (702.96a), things without a name (201.2c)
 * and investigating twice in a loop over players (701.16a). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes58ScenariosTest {
    private val bear = Cards.invent("Hollow Bear C58", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre C58", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val plusOne = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 20) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. A land that can't enter the battlefield can't be played

    private val turnkey = Cards.invent("Soul Turnkey C58", "{2}", "Artifact Creature — Golem", "Permanent cards in graveyards can't enter the battlefield.", "2/1")
    private val digger = Cards.invent("Barrow Digger C58", "{2}{G}", "Creature — Badger", "You may play lands from your graveyard.", "2/3")
    private val cage = Cards.invent("Bone Cage C58", "{1}", "Artifact", "Creature cards in graveyards and libraries can't enter the battlefield.")
    private val grove = Cards.invent("Waking Grove C58", null, "Land Creature — Forest Dryad", "", "1/1")

    private fun Scenario.lands() = Engine.options(state, alice.id).filterIsInstance<Input.PlayLand>().map { it.card }.toSet()

    // CR 116.2a, 101.2: playing it is putting it onto the battlefield, which can't happen: her land play is left for the Island
    @Test
    fun aLandThatCantEnterCantBePlayed() = scenario(players = 3) {
        bob.battlefield(turnkey)
        alice.battlefield(digger)
        alice.graveyard("Forest")
        alice.hand("Island")
        assertEquals(setOf(card("Island")), lands())
        assertFailsWith<IllegalArgumentException> { alice.plays("Forest") }
        alice.plays("Island")
        expect { alice.battlefield has "Island"; alice.graveyard has "Forest" }
    }

    // CR 614.17d: only what the effect is about, as it would be on the battlefield
    @Test
    fun aLandTheEffectIsntAboutIsPlayed() = scenario(players = 3) {
        bob.battlefield(cage)
        alice.battlefield(digger)
        alice.graveyard("Forest", grove)
        assertEquals(setOf(card("Forest")), lands())
        alice.plays("Forest")
        expect { alice.battlefield has "Forest" }
    }

    // CR 608.2g: nor as an ability resolves
    private val marid = Cards.invent("Corked Marid C58", "{3}{U}{U}", "Creature — Djinn",
        "{2}{U}{U}: Reveal the top card of your library. You may play that card without paying its mana cost. If you don't, exile it.", "4/4")

    @Test
    fun norAsAnAbilityResolves() = listOf(true, false).forEach { prohibited ->
        scenario(players = 3) {
            if (prohibited) bob.battlefield(cage)
            alice.battlefield(marid)
            alice.library(grove, "Island")
            alice.activatesWithoutCosts(marid)
            playOut(grove)
            expect { if (prohibited) alice.exile has grove else alice.battlefield has grove }
        }
    }

    // ---- 2. Another creature's deathtouch and excess damage

    private val warden = Cards.invent("Gate Warden C58", "{3}{W}", "Creature — Giant", "This creature can block any number of creatures.", "1/6")
    private val rat = Cards.invent("Gutter Rat C58", "{B}", "Creature — Rat", "Deathtouch", "1/1")
    private val rhino = Cards.invent("Plated Rhino C58", "{4}{G}", "Creature — Rhino", "", "5/5")
    private val matriarch = Cards.invent("Scaled Matriarch C58", "{2}{R}{G}{W}", "Legendary Creature — Dragon",
        "At the beginning of your end step, if a creature or planeswalker an opponent controlled was dealt excess damage this turn, create a 4/4 red Dragon creature token with flying.", "5/5")

    // CR 702.2c, 120.10: the Rat's 1 is lethal damage, so the Rhino's 5 is excess, in whatever order they attack; without the Rat's, 5 on 6 toughness isn't
    @Test
    fun deathtouchDamageMakesTheOthersExcess() = listOf(listOf(rat, rhino) to true, listOf(rhino, rat) to true, listOf(rhino, bear) to true, listOf(rhino) to false).forEach { (attackers, excess) ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(matriarch, *attackers.toTypedArray())
            bob.battlefield(warden)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(*attackers.toTypedArray(), defender = "bob")
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(*attackers.map { warden to it }.toTypedArray())
            advanceTo(TurnStep.CombatDamage)
            playOut()
            advanceTo(TurnStep.End)
            playOut()
            assertEquals(if (excess) 1 else 0, state.battlefield.count { state.objOrThrow(it).isToken }, "$attackers")
        }
    }

    // ---- 3. Blighting without a creature

    private val blighter = Cards.invent("Mirefen Blighter C58", "{1}{B}", "Sorcery", "Each opponent blights 1. (They each put a -1/-1 counter on a creature they control.)")
    /** "Whenever an opponent blights, you gain 1 life." */
    private val chronicler = Cards.define("Mirefen Chronicler C58", CardDefinition(Layout.Normal, listOf(FaceDefinition("Mirefen Chronicler C58", ManaCost.parse("{1}{B}"),
        types = listOf(CardType.Enchantment), abilities = listOf(Ability.Triggered(Trigger.On(listOf(EventPattern.KeywordActionDone(KeywordActionKind.Blight, PlayerFilter.Opponent))),
            Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(1)))))))))))

    // CR 701.68d: whatever actually happened: Carol, who controls no creature, blighted too
    @Test
    fun aPlayerWithoutACreatureStillBlights() = scenario(players = 3) {
        alice.battlefield(chronicler)
        bob.battlefield(bear)
        alice.hand(blighter)
        alice.castsWithoutCosts(blighter)
        playOut()
        expect {
            alice.life shouldBe 22
            bear.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 1
        }
    }

    // ---- 4. "As though it weren't blocked" with trample over planeswalkers

    private val unblocked = "You may have this creature assign its combat damage as though it weren't blocked."
    private val overWalkers = "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)"
    private val hornwurm = Cards.invent("Looming Hornwurm C58", "{5}{G}{G}", "Creature — Wurm", "$overWalkers\n$unblocked", "7/7")
    private val thorn = Cards.invent("Bramble Colossus C58", "{5}{G}{G}", "Creature — Elemental", unblocked, "7/7")
    private val raider = Cards.invent("Pouncing Raider C58", "{3}{G}", "Creature — Beast", overWalkers, "3/3")
    private val wall = Cards.invent("Mossy Wall C58", "{2}{W}", "Creature — Wall", "Defender", "2/8")
    private val pia = Cards.invent("Pia, Canal Keeper C58", "{2}{U}", "Legendary Planeswalker — Pia", "[+1]: Draw a card.", loyalty = "3")

    private fun Scenario.fight(attackers: List<String>, blocks: List<Pair<String, String>>, defender: TargetRef) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, attackers.map { Attack(card(it), defender) }))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(*blocks.toTypedArray())
        var guard = 20
        while (pending == null && guard-- > 0 && state.turn.step != TurnStep.EndOfCombat) allPass()
    }

    private fun Scenario.divides(source: String, vararg shares: Pair<String, Int>) {
        assertEquals(card(source), decision<Decision.Divide>().source)
        answer(Answer.Division(shares.map { (to, n) -> Share(target(to), n) }))
    }

    private fun Scenario.piaAttackedBy(vararg attackers: String, blocks: List<Pair<String, String>>) {
        libraries()
        alice.battlefield(*attackers)
        bob.battlefield(wall, ogre)
        bob.battlefield(pia, counters = listOf(CounterKind.Loyalty to 3))
        fight(attackers.toList(), blocks, target(pia))
    }

    // CR 510.1b, c, 702.19c: as an unblocked creature: at least 3 to Pia, the rest to her or Bob; blocked by one creature or two
    @Test
    fun asThoughUnblockedItTramplesOverThePlaneswalker() = listOf(listOf(wall to hornwurm), listOf(wall to hornwurm, ogre to hornwurm)).forEach { blocks ->
        scenario(players = 3) {
            piaAttackedBy(hornwurm, blocks = blocks)
            assertFailsWith<IllegalArgumentException> { divides(hornwurm, pia to 2, "bob" to 5) }
            assertFailsWith<IllegalArgumentException> { divides(hornwurm, wall to 1, pia to 3, "bob" to 3) }
            assertFailsWith<IllegalArgumentException> { divides(hornwurm, pia to 3, "carol" to 4) }
            divides(hornwurm, pia to 3, "bob" to 4)
            playOut()
            expect {
                bob.life shouldBe 16
                bob.graveyard has pia
                bob.battlefield has wall
                bob.battlefield has ogre
            }
        }
    }

    // CR 510.1c: or all to Pia, or as a blocked creature
    @Test
    fun orAllToThePlaneswalkerOrTheBlocker() = listOf(pia, wall).forEach { to ->
        scenario(players = 3) {
            piaAttackedBy(hornwurm, blocks = listOf(wall to hornwurm))
            assertEquals(listOf(Share(target(wall), 7)), decision<Decision.Divide>().suggested)
            divides(hornwurm, to to 7)
            playOut()
            expect { bob.life shouldBe 20 }
            assertEquals(if (to == wall) 7 else 0, state.objOrThrow(card(wall)).damage)
        }
    }

    // CR 510.1e, 702.19c: the Raider, asked first, tramples over Pia with what the blocked Colossus gives her as though it weren't blocked
    @Test
    fun anotherReliesOnDamageAssignedAsThoughUnblocked() = scenario(players = 3) {
        piaAttackedBy(raider, thorn, blocks = listOf(wall to thorn))
        val first = card(raider) == decision<Decision.Divide>().source
        if (!first) { divides(thorn, pia to 7); divides(raider, "bob" to 3) }
        else { divides(raider, "bob" to 3); assertFailsWith<IllegalArgumentException> { divides(thorn, wall to 7) }; divides(thorn, pia to 7) }
        playOut()
        expect { bob.life shouldBe 17; bob.graveyard has pia }
    }

    // CR 510.1c: without trample two blockers leave all or none to the player
    @Test
    fun withoutTrampleItIsAllOrNone() = scenario(players = 3) {
        libraries()
        alice.battlefield(thorn)
        bob.battlefield(bear, ogre)
        fight(listOf(thorn), listOf(bear to thorn, ogre to thorn), target("bob"))
        assertFailsWith<IllegalArgumentException> { divides(thorn, bear to 2, ogre to 3, "bob" to 2) }
        divides(thorn, "bob" to 7)
        playOut()
        expect { bob.life shouldBe 13 }
    }

    // ---- 5. Counters for the permanent as it will exist

    private val banner = Cards.invent("Elfhame Banner C58", "{2}", "Artifact", "Creatures you control are Elves in addition to their other types.")
    /** "This creature enters with a +1/+1 counter on it for each other creature you control that shares a creature type with it." */
    private val chief = Cards.define("Kinbound Chief C58", CardDefinition(Layout.Normal, listOf(FaceDefinition("Kinbound Chief C58", ManaCost.parse("{2}{R}"),
        types = listOf(CardType.Creature), subtypes = listOf(Subtype("Goblin")), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
        abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(plusOne, Value.Count(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature),
                ObjectFilter.ControlledBy(PlayerFilter.You), ObjectFilter.Not(ObjectFilter.Is(Objects.Self)),
                ObjectFilter.Shares(SharedQuality.CreatureType, Objects.Self))))))))), affects = Affected.Objects(Objects.Self)))))))

    // CR 614.12: on the battlefield it will be a Goblin Elf, which the two others share; without the Banner it shares nothing
    @Test
    fun countersAreCountedForTheTypesItWillHave() = listOf(true, false).forEach { elves ->
        scenario(players = 3) {
            if (elves) alice.battlefield(banner)
            alice.battlefield(bear, ogre)
            bob.battlefield(bear)
            alice.hand(chief)
            alice.castsWithoutCosts(chief)
            allPass()
            expect { chief.counters(plusOne) shouldBe if (elves) 2 else 0 }
        }
    }

    // ---- 6. Overload and a spliced text's trigger

    private val overloaded = "(You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")"
    private val spliced = "Splice onto instant or sorcery {2}{R} (As you cast an instant or sorcery spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)"
    private val gale = Cards.invent("Scouring Gale C58", "{U}", "Instant", "Tap target creature you don't control.\nOverload {2}{U} $overloaded")
    private val thought = Cards.invent("Kindled Thought C58", "{1}{R}", "Instant", "Draw a card. When you do, this spell deals 2 damage to target creature.\n$spliced")
    private val choices = Cards.invent("Forked Thought C58", "{1}{R}", "Instant",
        "Choose one —\n• Forked Thought C58 deals 2 damage to target creature.\n• You gain 2 life.\n$spliced")

    private fun Scenario.splicedOntoTheGale(splice: String, overload: Boolean) {
        libraries()
        alice.battlefield(*Array(4) { "Mountain" }, *Array(4) { "Island" })
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.hand(gale, splice)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(gale) && (it.way.alternative != null) == overload })
        var guard = 10
        while (pending != null && guard-- > 0) when (val d = pending) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.Modes -> answer(Answer.Modes(listOf(0)))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(bear))))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("Unexpected $d")
        }
    }

    // CR 702.96a, 702.47c, 613.8a: "target" of the "When you do" trigger is "each" too; not overloaded, it targets
    @Test
    fun overloadChangesASplicedTextsTrigger() {
        scenario(players = 3) {
            splicedOntoTheGale(thought, overload = true)
            allPass()
            assertNull(pending)
            playOut()
            expect { bob.graveyard has bear }
            assertEquals(2, state.objOrThrow(card(ogre)).damage)
        }
        scenario(players = 3) {
            splicedOntoTheGale(thought, overload = false)
            allPass()
            answer(Answer.Targets(listOf(target(ogre))))
            playOut()
            expect { bob.battlefield has bear }
            assertEquals(2, state.objOrThrow(card(ogre)).damage)
        }
    }

    // CR 702.96a, 700.2: and a mode's
    @Test
    fun overloadChangesASplicedTextsMode() = scenario(players = 3) {
        splicedOntoTheGale(choices, overload = true)
        allPass()
        assertNull(pending)
        expect { bob.graveyard has bear }
        assertEquals(2, state.objOrThrow(card(ogre)).damage)
    }

    // ---- 7. A different name than others

    private val specimen = Cards.invent("Novel Specimen C58", "{2}{U}", "Sorcery", "Gain control of target creature with a different name than each creature you control.")
    private val manifester = Cards.invent("Veiled Sower C58", "{1}{G}", "Sorcery", "Manifest the top card of your library.")

    // CR 201.2c: a face-down creature has no name, so none different from the others'
    @Test
    fun aCreatureWithoutANameHasNoDifferentName() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        bob.battlefield(bear, ogre)
        bob.hand(manifester)
        alice.hand(specimen)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(manifester)
        allPass()
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).faceDown })
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        perform(Input.Cast(alice.id, card(specimen)))
        assertEquals(listOf<TargetRef>(target(ogre)), decision<Decision.Targets>().options)
    }

    // ---- 8. Investigating twice in a loop over players

    private val clueWarden = Cards.invent("Clue Warden C58", "{2}{W}", "Creature — Human Detective", "Whenever one or more tokens enter, put a +1/+1 counter on this creature.", "1/1")
    /** "Each player investigates twice." */
    private val inquest = Cards.define("Village Inquest C58", CardDefinition(Layout.Normal, listOf(FaceDefinition("Village Inquest C58", ManaCost.parse("{2}{U}"),
        types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player",
            listOf(Step.Do(Effect.Action(KeywordAction.Investigate(Value.Fixed(2))))), together = true)))))))))

    private val questions = Cards.invent("Pressing Questions C58", "{2}{U}", "Sorcery", "Each opponent may discard a card. If they don't, investigate twice.")

    // CR 701.16a: one Clue after the other, two events
    @Test
    fun investigatingTwiceForAnOpponentIsTwoEvents() = scenario {
        alice.battlefield(clueWarden)
        alice.hand(questions)
        bob.hand(ogre)
        alice.castsWithoutCosts(questions)
        allPass()
        answer(Answer.YesNo(false))
        playOut()
        assertEquals(2, state.battlefield.count { state.objOrThrow(it).isToken })
        expect { clueWarden.counters(plusOne) shouldBe 2 }
    }

    // CR 701.16a, 608.2f: each player's first Clue at once, then each player's second: two events
    @Test
    fun investigatingTwiceIsTwoEventsForAllPlayers() = scenario(players = 3) {
        alice.battlefield(clueWarden)
        alice.hand(inquest)
        alice.castsWithoutCosts(inquest)
        playOut()
        expect { clueWarden.counters(plusOne) shouldBe 2 }
        players.forEach { p -> assertEquals(2, state.battlefield.count { state.objOrThrow(it).isToken && view()[it]?.controller == p.id }) }
        assertTrue(state.stack.isEmpty())
    }
}
