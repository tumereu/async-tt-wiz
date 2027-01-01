package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 03: transforming double-faced cards (CR 701.27, 712), most of them werewolves, and a Wolf that keeps them from turning back. */
class DkaChunk03TransformTest {
    private val human = sub("Human")
    private val front = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature."
    private val back = "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature."

    /** "If that artifact is put into a graveyard this way, this creature deals 3 damage to that artifact's controller." (a token too, CR 111.7, 608.2h) */
    private val damageIfInGraveyard = ifThen(Condition.Compare(Value.Count(Objects.Bound("destroyed")), Comparison.AtLeast, n(1)),
        damage(3, Recipients(players = Players.ControllerOf(target("artifact")))))

    // CR 701.27f; CR 603.5: the destruction is chosen on resolution; CR 614.6: only an artifact that reached a graveyard counts
    @Test
    fun feveredRunaway() = cardFaces(Layout.Transform,
        card(
            name = "Fevered Runaway",
            cost = "{3}{R}",
            type = "Creature — Human Werewolf",
            pt = "3/2",
            text = front,
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Runaway Render",
            cost = null,
            type = "Creature — Werewolf",
            pt = "5/4",
            colorIndicator = "R",
            text = """
                Whenever this creature transforms into Runaway Render, you may destroy target artifact. If that artifact is put into a graveyard this way, this creature deals 3 damage to that artifact's controller.
                $back
            """,
        ) to abilities(
            triggered(on(transformsInto("Runaway Render")),
                Step.May(listOf(doing(Effect.Destroy(target("artifact"), preBind = "destroyed", arrivedOnly = true))), player = Players.You),
                damageIfInGraveyard,
                targets = listOf(slot("artifact", artifact))),
            werewolfBack,
        ),
    )

    // The same sentence after a destruction that isn't optional
    @Test
    fun forgefireRebuke() = card(
        name = "Forgefire Rebuke",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Destroy target artifact. If that artifact is put into a graveyard this way, Forgefire Rebuke deals 3 damage to that artifact's controller.",
    ) parsesTo abilities(
        spell(doing(Effect.Destroy(target("artifact"), preBind = "destroyed", arrivedOnly = true)), damageIfInGraveyard, targets = listOf(slot("artifact", artifact))),
    )

    // CR 103.4: the starting life total; checked after the life is gained (CR 608.2c)
    @Test
    fun gobletOfMercies() = cardFaces(Layout.Transform,
        card(
            name = "Goblet of Mercies",
            cost = "{3}",
            type = "Artifact",
            text = "{T}: You gain 1 life. Then if you have at least 10 life more than your starting life total, transform this artifact.",
        ) to abilities(
            activated(cost(tap), gainLife(1), ifThen(Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast,
                Value.Sum(listOf(Value.StartingLife(Players.You), n(10)))), transformSelf)),
        ),
        card(
            name = "Goblet of Sorrows",
            cost = null,
            type = "Artifact",
            text = "{T}: Target player loses 5 life.",
        ) to abilities(
            activated(cost(tap), loseLife(5, Players.Target("player")), targets = listOf(targetPlayer)),
        ),
    )

    // CR 602.1a: tapping the Vampire is part of the cost
    @Test
    fun thrallOfTheManor() = cardFaces(Layout.Transform,
        card(
            name = "Thrall of the Manor",
            cost = "{2}{B}",
            type = "Creature — Human",
            pt = "2/2",
            text = "{T}, Tap an untapped Vampire you control: Transform this creature.",
        ) to abilities(
            activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(sub("Vampire"), n(1)))), transformSelf),
        ),
        card(
            name = "Steward of the Manor",
            cost = null,
            type = "Creature — Vampire",
            pt = "4/4",
            colorIndicator = "B",
        ) to abilities(),
    )

    // CR 509.1c: a requirement on the defending player
    @Test
    fun backroadRecluse() = cardFaces(Layout.Transform,
        card(
            name = "Backroad Recluse",
            cost = "{1}{R}",
            type = "Creature — Human Werewolf",
            pt = "2/1",
            text = front,
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Backroad Terror",
            cost = null,
            type = "Creature — Werewolf",
            pt = "3/2",
            colorIndicator = "R",
            text = """
                This creature must be blocked if able.
                $back
            """,
        ) to abilities(
            static(Mechanic.MustBeBlocked),
            werewolfBack,
        ),
    )

    // CR 701.27f; CR 115.1: the creature is one of the targeted player's or of the targeted planeswalker's controller; CR 120.2: dealt at once
    @Test
    fun wardenOfTheHighlands() = cardFaces(Layout.Transform,
        card(
            name = "Warden of the Highlands",
            cost = "{2}{R}{G}",
            type = "Creature — Human Werewolf",
            pt = "2/2",
            text = """
                Whenever this creature enters or transforms into Warden of the Highlands, create a 2/2 green Wolf creature token and you gain 2 life.
                $front
            """,
        ) to abilities(
            triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), transformsInto("Warden of the Highlands"))),
                create(wolf), gainLife(2)),
            werewolfFront,
        ),
        card(
            name = "Despot of the Highlands",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/4",
            colorIndicator = "RG",
            text = """
                Trample
                Whenever this creature transforms into Despot of the Highlands, it deals 2 damage to target opponent or planeswalker and 2 damage to up to one target creature that player or that planeswalker's controller controls.
                $back
            """,
        ) to abilities(
            Keyword.Trample,
            triggered(on(transformsInto("Despot of the Highlands")),
                atOnce(damage(2, Recipients(target = "opponent or planeswalker")), damage(2, toObjects(target("creature")))),
                targets = listOf(
                    TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(arcanum.api.CardType.Planeswalker), PlayerFilter.Opponent),
                        min = n(1), max = n(1)),
                    slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(
                        PlayerFilter.Is(Players.Target("opponent or planeswalker")),
                        PlayerFilter.Is(Players.ControllerOf(target("opponent or planeswalker"))))))), min = 0))),
            werewolfBack,
        ),
    )

    // CR 101.2: "can't" wins over an instruction to transform; only Werewolves that aren't Humans are held
    @Test
    fun thicketwolf() = card(
        name = "Thicketwolf",
        cost = "{1}{R}{G}",
        type = "Creature — Wolf",
        pt = "2/2",
        text = """
            Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            Each other creature you control that's a Wolf or a Werewolf gets +1/+1.
            Non-Human Werewolves you control can't transform.
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you, or(sub("Wolf"), sub("Werewolf"))))),
        static(Mechanic.CantTransform, affects = Objects.Each(and(not(human), sub("Werewolf"), you))),
    )

    @Test
    fun dunholtCrone() = cardFaces(Layout.Transform,
        card(
            name = "Dunholt Crone",
            cost = "{2}{G}",
            type = "Creature — Human Werewolf",
            pt = "1/2",
            text = front,
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Gildpelt Werewolf",
            cost = null,
            type = "Creature — Werewolf",
            pt = "4/5",
            colorIndicator = "G",
            text = """
                Whenever this creature deals combat damage to a player, draw a card.
                $back
            """,
        ) to abilities(
            triggered(combatDamageToAPlayer, draw(1)),
            werewolfBack,
        ),
    )

    // CR 603.7: a delayed trigger; CR 712.11a: back face up; "your": whoever controlled the creature that died
    @Test
    fun steadfastTemplar() = cardFaces(Layout.Transform,
        card(
            name = "Steadfast Templar",
            cost = "{W}{W}",
            type = "Creature — Human Soldier",
            pt = "2/2",
            text = """
                Vigilance
                When this creature dies, return it to the battlefield transformed under your control at the beginning of the next end step.
            """,
        ) to abilities(
            Keyword.Vigilance,
            triggered(diesSelf,
                Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
                doing(Effect.CreateDelayedTrigger(nextEndStep, Instructions(steps = listOf(doing(Effect.Move(Objects.Bound("sacrificed"),
                    Destination(Zone.Battlefield, transformed = true, controller = Players.You)))))))),
        ),
        card(
            name = "Unquiet Templar",
            cost = null,
            type = "Creature — Zombie Soldier",
            pt = "2/1",
            colorIndicator = "B",
            text = "This creature can't block.",
        ) to abilities(
            static(Mechanic.CantBlock(ObjectFilter.Any)),
        ),
    )

    // CR 102.3, 603.2: each opponent's spells, the damage to the one who cast it
    @Test
    fun emberpeakMystic() = cardFaces(Layout.Transform,
        card(
            name = "Emberpeak Mystic",
            cost = "{3}{R}",
            type = "Creature — Human Shaman Werewolf",
            pt = "3/2",
            text = front,
        ) to abilities(
            werewolfFront,
        ),
        card(
            name = "Emberpeak Magebane",
            cost = null,
            type = "Creature — Werewolf",
            pt = "5/5",
            colorIndicator = "R",
            text = """
                Whenever an opponent casts a spell, this creature deals 2 damage to that player.
                $back
            """,
        ) to abilities(
            triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), damage(2, Recipients(players = Players.EventPlayer))),
            werewolfBack,
        ),
    )

    // CR 701.21a: you sacrifice one if you control one, and only without one is the rest done (CR 608.2c)
    @Test
    fun famishedTempter() = cardFaces(Layout.Transform,
        card(
            name = "Famished Tempter",
            cost = "{3}{B}{B}",
            type = "Creature — Demon",
            pt = "4/4",
            text = "Sacrifice a Human: Transform this creature. Activate only as a sorcery.",
        ) to abilities(
            activated(cost(sacrificeA(human)), transformSelf, rules = asSorcery),
        ),
        card(
            name = "Tyrant of Hunger",
            cost = null,
            type = "Creature — Demon",
            pt = "9/9",
            colorIndicator = "B",
            text = """
                Flying, trample
                At the beginning of your upkeep, sacrifice a Human. If you can't, tap this creature and it deals 9 damage to you.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.Trample,
            triggered(yourUpkeep,
                Step.Choose(Choice.Objects(and(human, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                ifThen(Condition.Not(Condition.NonEmpty("sacrificed")), tapIt(Objects.Self), damage(9, Recipients(players = Players.You)))),
        ),
    )

    // CR 605.1a: mana abilities
    @Test
    fun spurnedForager() = cardFaces(Layout.Transform,
        card(
            name = "Spurned Forager",
            cost = "{1}{G}",
            type = "Creature — Human Werewolf",
            pt = "1/1",
            text = """
                {T}: Add {G}.
                $front
            """,
        ) to abilities(
            addOne("{G}"),
            werewolfFront,
        ),
        card(
            name = "Moonmarked Forager",
            cost = null,
            type = "Creature — Werewolf",
            pt = "2/2",
            colorIndicator = "G",
            text = """
                Vigilance
                {T}: Add {G}{G}.
                $back
            """,
        ) to abilities(
            Keyword.Vigilance,
            addOne("{G}{G}"),
            werewolfBack,
        ),
    )

    // CR 602.5b: each face's ability has its own limit
    @Test
    fun fangmarkedPrisoner() = cardFaces(Layout.Transform,
        card(
            name = "Fangmarked Prisoner",
            cost = "{G}",
            type = "Creature — Human Werewolf",
            pt = "1/1",
            text = """
                {1}{G}: This creature gets +2/+2 until end of turn. Activate only once each turn.
                $front
            """,
        ) to abilities(
            oncePerTurn("{1}{G}", pump(Objects.Self, 2, 2)),
            werewolfFront,
        ),
        card(
            name = "Greatpack Slayer",
            cost = null,
            type = "Creature — Werewolf",
            pt = "2/2",
            colorIndicator = "G",
            text = """
                {3}{G}: This creature gets +4/+4 until end of turn. Activate only once each turn.
                $back
            """,
        ) to abilities(
            oncePerTurn("{3}{G}", pump(Objects.Self, 4, 4)),
            werewolfBack,
        ),
    )

    /** "Activate only once each turn." */
    private fun oncePerTurn(cost: String, effect: Step): Ability = activated(manaCost(cost), effect, rules = anyTime.copy(perTurn = 1))
}
