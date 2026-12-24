package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 02: transforming double-faced cards (CR 701.27, 712): the werewolves' "last turn" conditions, an attacker that
 * isn't blocked (CR 509.3g), and characteristic-defining abilities that count every player's cards (CR 604.3).
 */
class SoiChunk02TransformTest {
    private val wolf: TokenSpec = creatureToken("Wolf", listOf(Color.Green), 2, 2)
    private val humanCleric: TokenSpec = creatureToken("Human Cleric", listOf(Color.White, Color.Black), 1, 1)
    private val ice: CounterKind = CounterKind.Named("ice")

    /** "This creature enters with [amount] [kind] counters on it." (a replacement effect, CR 614.1c) */
    private fun entersWith(kind: CounterKind, amount: arcanum.api.Value): Ability = static(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersWithCounters(kind, amount))))

    /** "Whenever this creature blocks or becomes blocked by a creature": once for each such creature (CR 509.3b, 509.3d). */
    private val blocksOrBecomesBlockedByACreature: Trigger = Trigger.On(listOf(
        EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true),
        EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)))

    // CR 509.3g: "attacks and isn't blocked", whatever it attacks; CR 118.12: "If you do" is about the payment; CR 509.1b: can't block or be blocked
    @Test
    fun elusivePenitent() = cardFaces(Layout.Transform,
        card(
            name = "Elusive Penitent",
            cost = "{2}{B}{B}",
            type = "Creature — Vampire Wizard",
            pt = "4/4",
            text = "{1}, Discard a card: Transform this creature.",
        ) to abilities(
            activated(cost(mana("{1}"), discardACard), transformSelf),
        ),
        card(
            name = "Shrouding Vapor",
            cost = null,
            type = "Creature — Elemental",
            pt = "0/1",
            text = """
                Hexproof, indestructible
                This creature can't block and can't be blocked.
                Whenever this creature attacks and isn't blocked, you may pay {2}{B}. If you do, transform it.
            """,
            colorIndicator = "U",
        ) to abilities(
            Keyword.Hexproof,
            Keyword.Indestructible,
            static(Mechanic.CantBlock(attackers = ObjectFilter.Any), Mechanic.CantBeBlocked),
            triggered(on(EventPattern.AttacksUnblocked(ObjectFilter.Is(Objects.Self))),
                Step.Pay(cost = cost(mana("{2}{B}")), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"), doing(Effect.Transform(Objects.EventObject(EventRole.Object))))),
        ),
    )

    // CR 604.3 (characteristic-defining: in every zone), 402.1: your hand on the front, every player's hand on the back
    @Test
    fun hearthsideSage() = cardFaces(Layout.Transform,
        card(
            name = "Hearthside Sage",
            cost = "{4}{G}",
            type = "Creature — Human Shaman Werewolf",
            pt = "*/*",
            text = """
                Hearthside Sage's power and toughness are each equal to the number of cards in your hand.
                When this creature enters, draw a card.
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))).let {
                static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true) },
            triggered(entersSelf, draw(1)),
            werewolfFront,
        ),
        card(
            name = "Hunger of the Elder Moon",
            cost = null,
            type = "Creature — Werewolf",
            pt = "*/*",
            text = """
                Vigilance, trample
                Hunger of the Elder Moon's power and toughness are each equal to the total number of cards in all players' hands.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "G",
        ) to abilities(
            Keyword.Vigilance,
            Keyword.Trample,
            count(inZone(Zone.Hand)).let { static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true) },
            werewolfBack,
        ),
    )

    // CR 614.1c: counted as it enters; every player's hand (CR 402.1)
    @Test
    fun devourerOfTheLost() = card(
        name = "Devourer of the Lost",
        cost = "{4}{G}{G}",
        type = "Creature — Elf Scout",
        pt = "0/0",
        text = "This creature enters with X +1/+1 counters on it, where X is the total number of cards in all players' hands.",
    ) parsesTo abilities(
        entersWith(p1p1, count(inZone(Zone.Hand))),
    )

    // CR 604.3, 404.1: the cards in every player's graveyard
    @Test
    fun sumOfAllEndings() = card(
        name = "Sum of All Endings",
        cost = "{3}{B}{G}",
        type = "Creature — Elemental",
        pt = "*/*",
        text = "Sum of All Endings's power and toughness are each equal to the number of cards in all graveyards.",
    ) parsesTo abilities(
        count(inZone(Zone.Graveyard)).let { static(Mechanic.SetPowerToughness(it, it), characteristicDefining = true) },
    )

    // CR 603.7b: the delayed trigger waits for the next upkeep, any player's; 701.27f: transforming into the face with that name; 120.3
    @Test
    fun wardenOfTheLastDawn() = cardFaces(Layout.Transform,
        card(
            name = "Warden of the Last Dawn",
            cost = "{3}{W}{W}",
            type = "Legendary Creature — Angel",
            pt = "4/4",
            text = """
                Flash
                Flying, vigilance
                When Warden of the Last Dawn enters, creatures you control gain indestructible until end of turn.
                When a non-Angel creature you control dies, transform Warden of the Last Dawn at the beginning of the next upkeep.
            """,
        ) to abilities(
            Keyword.Flash,
            Keyword.Flying,
            Keyword.Vigilance,
            triggered(entersSelf, gains(Objects.Each(creatureYouControl), Keyword.Indestructible)),
            triggered(dies(and(not(sub("Angel")), creature, you)), delayed(eachUpkeep, transformSelf)),
        ),
        card(
            name = "Cleanser of the Last Dawn",
            cost = null,
            type = "Legendary Creature — Angel",
            pt = "6/5",
            text = """
                Flying
                When this creature transforms into Cleanser of the Last Dawn, it deals 3 damage to each other creature and each opponent.
            """,
            colorIndicator = "R",
        ) to abilities(
            Keyword.Flying,
            triggered(transformsInto("Cleanser of the Last Dawn"),
                damage(3, Recipients(objects = Objects.Each(and(another, creature)), players = Players.Each(PlayerFilter.Opponent)))),
        ),
    )

    // CR 606.4: loyalty abilities; 115.6: "up to one"; 114.4: the emblem's static ability works in the command zone, its granted ability is each
    // creature's own ("its power")
    @Test
    fun kethraOfTheWildMoon() = cardFaces(Layout.Transform,
        card(
            name = "Kethra of the Wild Moon",
            cost = "{2}{R}{G}",
            type = "Legendary Planeswalker — Arlinn",
            text = """
                [+1]: Until end of turn, up to one target creature gets +2/+2 and gains vigilance and haste.
                [0]: Create a 2/2 green Wolf creature token. Transform Kethra of the Wild Moon.
            """,
            loyalty = "3",
        ) to abilities(
            loyalty(1, pump(target("creature"), 2, 2, has(Keyword.Vigilance, Keyword.Haste)), targets = listOf(slot("creature", creature, min = 0))),
            loyalty(0, create(wolf), transformSelf),
        ),
        card(
            name = "Kethra, Moon-Sworn",
            cost = null,
            type = "Legendary Planeswalker — Arlinn",
            text = """
                [+1]: Creatures you control get +1/+1 and gain trample until end of turn.
                [−1]: Kethra deals 3 damage to any target. Transform Kethra.
                [−6]: You get an emblem with "Creatures you control have haste and '{T}: This creature deals damage equal to its power to any target.'"
            """,
            colorIndicator = "RG",
        ) to abilities(
            loyalty(1, pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Trample))),
            loyalty(-1, damage(3, toAny), transformSelf, targets = listOf(anyTarget)),
            loyalty(-6, doing(Effect.CreateEmblem(listOf(static(
                has(Keyword.Haste, activated(cost(tap), damage(power(Objects.Self), toAny), targets = listOf(anyTarget))),
                affects = Objects.Each(creatureYouControl))), Players.You))),
        ),
    )

    // CR 301.5: equipped: an Equipment is attached to it; 603.4: the intervening "if"; 610.3: exiled until this creature leaves the battlefield
    @Test
    fun pilgrimsOfTheSilverPath() = cardFaces(Layout.Transform,
        card(
            name = "Pilgrims of the Silver Path",
            cost = "{3}{W}",
            type = "Creature — Human Cleric",
            pt = "3/3",
            text = "At the beginning of your end step, if this creature is equipped, transform it.",
        ) to abilities(
            triggered(yourEndStep, transformSelf, interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.Attached(attachments = equipment))),
        ),
        card(
            name = "Inquisitors of the Silver Path",
            cost = null,
            type = "Creature — Human Cleric",
            pt = "4/4",
            text = "When this creature transforms into Inquisitors of the Silver Path, you may exile another target creature until this creature leaves the battlefield.",
            colorIndicator = "W",
        ) to abilities(
            triggered(transformsInto("Inquisitors of the Silver Path"),
                Step.May(listOf(doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self))), player = Players.You),
                targets = listOf(slot("creature", and(another, creature)))),
        ),
    )

    // CR 611.3a: the back face's bonus covers whatever creatures of yours are attacking
    @Test
    fun outriderOfTheRedMoor() = cardFaces(Layout.Transform,
        card(
            name = "Outrider of the Red Moor",
            cost = "{1}{R}{R}",
            type = "Creature — Human Scout Werewolf",
            pt = "3/3",
            text = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.",
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Red Moor Mauler",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/3",
            text = """
                Attacking creatures you control get +1/+0 and have trample.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "R",
        ) to abilities(
            static(pt(1, 0), has(Keyword.Trample), affects = Objects.Each(and(attacking, creature, you))),
            werewolfBack,
        ),
    )

    @Test
    fun hollowLaneButcher() = cardFaces(Layout.Transform,
        card(
            name = "Hollow Lane Butcher",
            cost = "{2}{R}",
            type = "Creature — Human Werewolf",
            pt = "2/2",
            text = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.",
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Howler of Hollow Lane",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/4",
            text = "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.",
            colorIndicator = "R",
        ) to abilities(
            werewolfBack,
        ),
    )

    // CR 701.20a: only the chosen creature card is revealed; 601.2f: the cost reduction is for creature spells you cast
    @Test
    fun nightwoodTracker() = cardFaces(Layout.Transform,
        card(
            name = "Nightwood Tracker",
            cost = "{1}{G}",
            type = "Creature — Human Warrior Werewolf",
            pt = "2/2",
            text = """
                {2}{G}: Look at the top three cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            activated(manaCost("{2}{G}"),
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                doing(Effect.Reveal(Objects.Bound("chosen"))),
                move(Objects.Bound("chosen"), Zone.Hand),
                move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
            werewolfFront,
        ),
        card(
            name = "Nightwood Packleader",
            cost = null,
            type = "Creature — Werewolf",
            pt = "3/3",
            text = """
                Creature spells you cast cost {1} less to cast.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "G",
        ) to abilities(
            static(Mechanic.CostChange(and(creature, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            werewolfBack,
        ),
    )

    @Test
    fun torchbearersOfHarrowHill() = cardFaces(Layout.Transform,
        card(
            name = "Torchbearers of Harrow Hill",
            cost = "{4}{R}",
            type = "Creature — Human Werewolf",
            pt = "5/4",
            text = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.",
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Ravagers of Harrow Hill",
            cost = null,
            type = "Creature — Werewolf",
            pt = "6/5",
            text = """
                Menace (This creature can't be blocked except by two or more creatures.)
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "R",
        ) to abilities(
            Keyword.Menace,
            werewolfBack,
        ),
    )

    // CR 608.2d: whether to transform the Werewolf that entered is chosen as the ability resolves
    @Test
    fun highwaymanOfHarrowHill() = cardFaces(Layout.Transform,
        card(
            name = "Highwayman of Harrow Hill",
            cost = "{2}{R}",
            type = "Creature — Human Rogue Werewolf",
            pt = "3/2",
            text = """
                Haste
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            Keyword.Haste,
            werewolfFront,
        ),
        card(
            name = "Harrow Hill Alpha",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/3",
            text = """
                Whenever a Werewolf you control enters, you may transform it.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "R",
        ) to abilities(
            triggered(enters(and(sub("Werewolf"), you)), Step.May(listOf(doing(Effect.Transform(Objects.EventObject(EventRole.After)))), player = Players.You)),
            werewolfBack,
        ),
    )

    // CR 603.4: "four or more creatures" counts this creature too; 604.3 on the back face
    @Test
    fun captainOfTheEastgateWatch() = cardFaces(Layout.Transform,
        card(
            name = "Captain of the Eastgate Watch",
            cost = "{1}{W}",
            type = "Creature — Human Soldier",
            pt = "2/2",
            text = "At the beginning of your upkeep, if you control four or more creatures, transform this creature.",
        ) to abilities(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), transformSelf, interveningIf = Condition.Exists(creatureYouControl, atLeast = 4)),
        ),
        card(
            name = "Voice of the Eastgate Cult",
            cost = null,
            type = "Creature — Human Cleric",
            pt = "*/*",
            text = """
                Voice of the Eastgate Cult's power and toughness are each equal to the number of creatures you control.
                At the beginning of your end step, create a 1/1 white and black Human Cleric creature token.
            """,
            colorIndicator = "W",
        ) to abilities(
            static(Mechanic.SetPowerToughness(count(creatureYouControl), count(creatureYouControl)), characteristicDefining = true),
            triggered(yourEndStep, create(humanCleric)),
        ),
    )

    // CR 602.5b: "Activate only once each turn"
    @Test
    fun scionOfTheOldEstate() = cardFaces(Layout.Transform,
        card(
            name = "Scion of the Old Estate",
            cost = "{1}{B}",
            type = "Creature — Vampire",
            pt = "2/1",
            text = "Discard a card: Transform this creature. Activate only once each turn.",
        ) to abilities(
            activated(cost(discardACard), transformSelf, rules = anyTime.copy(perTurn = 1)),
        ),
        card(
            name = "Scion Unveiled",
            cost = null,
            type = "Creature — Vampire Berserker",
            pt = "3/2",
            text = "Flying",
            colorIndicator = "B",
        ) to abilities(
            Keyword.Flying,
        ),
    )

    // CR 601.2i, 603.2: each opponent's spell while it is your turn
    @Test
    fun hermitOfTheAlderGrove() = cardFaces(Layout.Transform,
        card(
            name = "Hermit of the Alder Grove",
            cost = "{2}{G}",
            type = "Creature — Human Werewolf",
            pt = "2/3",
            text = """
                Whenever an opponent casts a spell during your turn, draw a card.
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), draw(1), triggersOnlyIf = Condition.YourTurn),
            werewolfFront,
        ),
        card(
            name = "Lone Howler of the Alder Grove",
            cost = null,
            type = "Creature — Werewolf",
            pt = "3/5",
            text = """
                Whenever an opponent casts a spell during your turn, draw two cards.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "G",
        ) to abilities(
            triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), draw(2), triggersOnlyIf = Condition.YourTurn),
            werewolfBack,
        ),
    )

    @Test
    fun timberlandCarter() = cardFaces(Layout.Transform,
        card(
            name = "Timberland Carter",
            cost = "{1}{G}",
            type = "Creature — Human Werewolf",
            pt = "2/1",
            text = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.",
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Timberland Render",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/2",
            text = """
                Trample
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "G",
        ) to abilities(
            Keyword.Trample,
            werewolfBack,
        ),
    )

    // CR 509.3b, 509.3d: once for each creature it blocks or that blocks it, "that creature" being that one
    @Test
    fun smithOfTheLowForge() = cardFaces(Layout.Transform,
        card(
            name = "Smith of the Low Forge",
            cost = "{1}{R}",
            type = "Creature — Human Shaman Werewolf",
            pt = "2/1",
            text = """
                Whenever this creature blocks or becomes blocked by a creature, this creature deals 1 damage to that creature.
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            triggered(blocksOrBecomesBlockedByACreature, damage(1, toObjects(Objects.EventObject(EventRole.OtherCombatant)))),
            werewolfFront,
        ),
        card(
            name = "Emberclaw Smith",
            cost = null,
            type = "Creature — Werewolf",
            pt = "3/2",
            text = """
                Whenever this creature blocks or becomes blocked by a creature, this creature deals 2 damage to that creature.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "R",
        ) to abilities(
            triggered(blocksOrBecomesBlockedByACreature, damage(2, toObjects(Objects.EventObject(EventRole.OtherCombatant)))),
            werewolfBack,
        ),
    )

    // CR 508.1c: a restriction, lifted while you control a creature with power 4 or greater, this one included
    @Test
    fun gentleSoulOfHarrowby() = cardFaces(Layout.Transform,
        card(
            name = "Gentle Soul of Harrowby",
            cost = "{1}{G}",
            type = "Creature — Human Shaman Werewolf",
            pt = "3/3",
            text = """
                This creature can't attack unless you control a creature with power 4 or greater.
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1))),
            werewolfFront,
        ),
        card(
            name = "Butcher of Harrowby",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/4",
            text = "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.",
            colorIndicator = "G",
        ) to abilities(
            werewolfBack,
        ),
    )

    // CR 109.2: "another permanent" is any permanent of yours but this one; 603.10a: the back face sees creatures die with it
    @Test
    fun harrowbyPreacher() = cardFaces(Layout.Transform,
        card(
            name = "Harrowby Preacher",
            cost = "{2}{W}",
            type = "Creature — Human Cleric",
            pt = "2/2",
            text = """
                Whenever this creature or another creature you control enters, you gain 1 life.
                {2}, {T}, Sacrifice another permanent: Transform this creature.
            """,
        ) to abilities(
            triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))), gainLife(1)),
            activated(cost(mana("{2}"), tap, sacrificeA(and(another, permanentFilter))), transformSelf),
        ),
        card(
            name = "Forsaken Acolyte",
            cost = null,
            type = "Creature — Human Cleric",
            pt = "2/4",
            text = "Whenever this creature or another creature you control dies, target opponent loses 1 life and you gain 1 life.",
            colorIndicator = "B",
        ) to abilities(
            triggered(dies(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))),
                loseLife(1, Players.Target("opponent")), gainLife(1), targets = listOf(targetOpponent)),
        ),
    )

    @Test
    fun lonesomeTrapper() = cardFaces(Layout.Transform,
        card(
            name = "Lonesome Trapper",
            cost = "{3}{G}",
            type = "Creature — Human Warrior Werewolf",
            pt = "3/4",
            text = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature.",
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "One Among the Hunters",
            cost = null,
            type = "Creature — Werewolf",
            pt = "5/6",
            text = "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.",
            colorIndicator = "G",
        ) to abilities(
            werewolfBack,
        ),
    )

    // CR 614.1c: it enters with the counters; 608.2c: "Then if" is checked after the counter is removed; 701.27f; 400.3: to their owners' hands
    @Test
    fun shapeUnderTheFrost() = cardFaces(Layout.Transform,
        card(
            name = "Shape Under the Frost",
            cost = "{1}{U}",
            type = "Creature — Horror",
            pt = "0/4",
            text = """
                Defender
                This creature enters with four ice counters on it.
                Whenever you cast an instant or sorcery spell, remove an ice counter from this creature. Then if it has no ice counters on it, transform it.
            """,
        ) to abilities(
            Keyword.Defender,
            entersWith(ice, n(4)),
            triggered(youCast(or(instant, sorcery)),
                doing(Effect.RemoveCounters(Objects.Self, ice, amount = n(1))),
                ifThen(Condition.ObjectMatches(Objects.Self, not(ObjectFilter.HasCounter(ice, atLeast = 1))), transformSelf)),
        ),
        card(
            name = "Horror Unfrozen",
            cost = null,
            type = "Creature — Kraken Horror",
            pt = "7/8",
            text = "When this creature transforms into Horror Unfrozen, return all non-Horror creatures to their owners' hands.",
            colorIndicator = "U",
        ) to abilities(
            triggered(transformsInto("Horror Unfrozen"), move(Objects.Each(and(not(sub("Horror")), creature)), Zone.Hand)),
        ),
    )

    // CR 202.2, 204: neither face has a colour indicator, so both are colourless
    @Test
    fun rampartGargoyle() = cardFaces(Layout.Transform,
        card(
            name = "Rampart Gargoyle",
            cost = "{1}",
            type = "Artifact Creature — Gargoyle",
            pt = "2/2",
            text = """
                Defender
                {6}: Transform this creature.
            """,
        ) to abilities(
            Keyword.Defender,
            activated(manaCost("{6}"), transformSelf),
        ),
        card(
            name = "Rampart Terror",
            cost = null,
            type = "Artifact Creature — Gargoyle Horror",
            pt = "4/2",
            text = "Flying",
        ) to abilities(
            Keyword.Flying,
        ),
    )

    // CR 118.3, 701.26a: the player paying the cost taps an untapped creature they control: implicit in the cost's choice of objects
    @Test
    fun harrowbyGossip() = cardFaces(Layout.Transform,
        card(
            name = "Harrowby Gossip",
            cost = "{W}",
            type = "Creature — Human",
            pt = "1/1",
            text = "{T}, Tap an untapped creature you control: Transform this creature.",
        ) to abilities(
            activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, n(1)))), transformSelf),
        ),
        card(
            name = "Harrowby Rabble",
            cost = null,
            type = "Creature — Human",
            pt = "2/3",
            text = """
                This creature attacks each combat if able.
                {2}: This creature gets +1/+0 until end of turn.
            """,
            colorIndicator = "R",
        ) to abilities(
            static(Mechanic.MustAttack()),
            activated(manaCost("{2}"), pump(Objects.Self, 1, 0)),
        ),
    )

    // CR 702.118a (skulk), 510.3a: combat damage to a player
    @Test
    fun unwelcomeHaunt() = cardFaces(Layout.Transform,
        card(
            name = "Unwelcome Haunt",
            cost = "{2}{U}",
            type = "Creature — Spirit",
            pt = "2/2",
            text = """
                Skulk (This creature can't be blocked by creatures with greater power.)
                When this creature deals combat damage to a player, transform it.
            """,
        ) to abilities(
            Keyword.Skulk,
            triggered(combatDamageToAPlayer, transformSelf),
        ),
        card(
            name = "Unhindered Haunt",
            cost = null,
            type = "Creature — Spirit",
            pt = "3/3",
            text = "This creature can't be blocked.",
            colorIndicator = "U",
        ) to abilities(
            static(Mechanic.CantBeBlocked),
        ),
    )

    @Test
    fun nightrunnerOfHarrowby() = cardFaces(Layout.Transform,
        card(
            name = "Nightrunner of Harrowby",
            cost = "{R}",
            type = "Creature — Human Werewolf",
            pt = "1/1",
            text = """
                Haste
                At the beginning of each upkeep, if no spells were cast last turn, transform this creature.
            """,
        ) to abilities(
            Keyword.Haste,
            werewolfFront,
        ),
        card(
            name = "Harrowby Prowler",
            cost = null,
            type = "Creature — Werewolf",
            pt = "2/2",
            text = """
                Menace (This creature can't be blocked except by two or more creatures.)
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature.
            """,
            colorIndicator = "R",
        ) to abilities(
            Keyword.Menace,
            werewolfBack,
        ),
    )

    // CR 118.3: five creatures as the cost; 608.2c: transform, then untap; 712.6d: with its back face up it is that creature, no land
    @Test
    fun abbeyOfThePaleCoast() = cardFaces(Layout.Transform,
        card(
            name = "Abbey of the Pale Coast",
            cost = null,
            type = "Land",
            text = """
                {T}: Add {C}.
                {5}, {T}, Pay 1 life: Create a 1/1 white and black Human Cleric creature token.
                {5}, {T}, Sacrifice five creatures: Transform this land, then untap it.
            """,
        ) to abilities(
            addOne("{C}"),
            activated(cost(mana("{5}"), tap, CostPart.PayLife(n(1))), create(humanCleric)),
            activated(cost(mana("{5}"), tap, CostPart.Sacrifice(CostObjects.Choose(creature, n(5)))), transformSelf, untapIt(Objects.Self)),
        ),
        card(
            name = "Prince of the Pale Coast",
            cost = null,
            type = "Legendary Creature — Demon",
            pt = "9/7",
            text = "Flying, lifelink, indestructible, haste",
            colorIndicator = "B",
        ) to abilities(
            Keyword.Flying,
            Keyword.Lifelink,
            Keyword.Indestructible,
            Keyword.Haste,
        ),
    )
}
