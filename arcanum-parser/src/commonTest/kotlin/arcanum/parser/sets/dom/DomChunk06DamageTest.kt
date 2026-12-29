package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 06: damage. Historic cast triggers (CR 700.6), a Saga whose token deals the damage (CR 608.2c), damage to each opponent and
 * what they control (CR 102.2, 120.3), to a target player and their creatures, to each of up to three targets (CR 115.6), and intervening ifs
 * (CR 603.4).
 */
class DomChunk06DamageTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 700.6 (historic: artifacts, legendaries and Sagas), 603.2, 102.2
    @Test
    fun cabalPaladin() = card(
        name = "Cinder Vow Templar",
        cost = "{3}{B}",
        type = "Creature — Human Knight",
        pt = "4/2",
        text = "Whenever you cast a historic spell, this creature deals 2 damage to each opponent. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(youCast(or(artifact, legendary, sub("Saga"))), damage(2, eachOpponent)),
    )

    // CR 715.2b (chapter abilities); CR 107.1a (half, rounded up), 111.4, 608.2c: "it" is the token just created, so the token deals the damage
    // (audit: the Saga was the source)
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun chainersTorment() = card(
        name = "Gravecaller's Anguish",
        cost = "{3}{B}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — This Saga deals 2 damage to each opponent and you gain 2 life.
            III — Create an X/X black Nightmare Horror creature token, where X is half your life total, rounded up. It deals X damage to you.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), damage(2, eachOpponent), gainLife(2)),
        chapter(3,
            Step.BindValue(halfYourLife, "X"),
            create(TokenSpec.Defined(
                FaceDefinition("Nightmare Horror Token", colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Nightmare"), Subtype("Horror")), power = PrintedNumber.X, toughness = PrintedNumber.X),
                power = Value.Bound("X"), toughness = Value.Bound("X"),
            ), bind = "token"),
            damage(Value.Bound("X"), Recipients(players = Players.You), source = Objects.Bound("token")),
        ),
    )
    private val halfYourLife = Value.Half(Value.LifeOf(Players.You), roundUp = true)

    // CR 120.3, 115.1 (a player or planeswalker target); CR 701.23 (search), the library shuffled only when searched
    @Test
    fun chandrasOutburst() = card(
        name = "Vessa's Flare",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = """
            Vessa's Flare deals 4 damage to target player or planeswalker.
            Search your library and/or graveyard for a card named Vessa, Kindled Adept, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))),
            steps = listOf(
                damage(4, Recipients(target = "player or planeswalker")),
                doing(Effect.Search(Players.You, ObjectFilter.Named("Vessa, Kindled Adept"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                Step.If(Condition.Searched("found", Zone.Library), then = listOf(shuffle)),
            ),
        )),
    )

    // CR 700.2 (modal spells), 120.3, 701.8
    @Test
    fun fieryIntervention() = card(
        name = "Blazing Arbitration",
        cost = "{4}{R}",
        type = "Sorcery",
        text = """
            Choose one —
            • Blazing Arbitration deals 5 damage to target creature.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        modal(
            mode(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        ),
    )

    // CR 603.2, 107.3a: X counts the Wizards you control as the ability resolves, this one included
    @Test
    fun firefistAdept() = card(
        name = "Sparkhand Adept",
        cost = "{4}{R}",
        type = "Creature — Human Wizard",
        pt = "3/3",
        text = "When this creature enters, it deals X damage to target creature an opponent controls, where X is the number of Wizards you control.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(and(sub("Wizard"), you)), toObjects(target("creature"))), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 603.4 (intervening if: another Wizard), 102.2
    @Test
    fun ghituJourneymage() = card(
        name = "Kiln Pathmage",
        cost = "{2}{R}",
        type = "Creature — Human Wizard",
        pt = "3/2",
        text = "When this creature enters, if you control another Wizard, this creature deals 2 damage to each opponent.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(2, eachOpponent), interveningIf = Condition.Exists(and(another, sub("Wizard"), you), 1)),
    )

    // CR 702.7 (first strike); CR 102.2, 120.3: each opponent and each creature and planeswalker any opponent controls, in one event (CR 608.2f)
    @Test
    fun goblinChainwhirler() = card(
        name = "Goblin Lashspinner",
        cost = "{R}{R}{R}",
        type = "Creature — Goblin Warrior",
        pt = "3/3",
        text = """
            First strike
            When this creature enters, it deals 1 damage to each opponent and each creature and planeswalker they control.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf, damage(1, Recipients(objects = Objects.Each(and(or(creature, planeswalker), opponents)), players = Players.Each(PlayerFilter.Opponent)))),
    )

    // CR 205.4e (legendary sorcery: the type line, no ability); CR 115.6 ("up to three targets": none at all is legal), 107.3, 120.3
    @Test
    fun jayasImmolatingInferno() = card(
        name = "Ressa's Ember Tide",
        cost = "{X}{R}{R}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Ressa's Ember Tide deals X damage to each of up to three targets.
        """,
    ) parsesTo abilities(
        spell(damage(Value.Announced("X"), toAny), targets = listOf(anyTarget.copy(min = n(0), max = n(3))), announced = listOf("X")),
    )

    // CR 508.1m, 603.4 (intervening if: a Chandra planeswalker you control), 115.4 (any target)
    @Test
    fun karplusanHound() = card(
        name = "Ashpeak Hound",
        cost = "{3}{R}",
        type = "Creature — Dog",
        pt = "3/3",
        text = "Whenever this creature attacks, if you control a Chandra planeswalker, this creature deals 2 damage to any target.",
    ) parsesTo abilities(
        triggered(attacksSelf, damage(2, toAny), targets = listOf(anyTarget), interveningIf = Condition.Exists(and(sub("Chandra"), planeswalker, you), 1)),
    )

    // CR 602.1, 118.3 (tap and sacrifice an artifact as the cost), 115.4
    @Test
    fun orcishVandal() = card(
        name = "Orcish Scrapper",
        cost = "{1}{R}",
        type = "Creature — Orc Warrior",
        pt = "1/1",
        text = "{T}, Sacrifice an artifact: This creature deals 2 damage to any target.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeA(artifact)), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 115.1, 702.9 (a target with flying), 120.3
    @Test
    fun pierceTheSky() = card(
        name = "Spear the Clouds",
        cost = "{1}{G}",
        type = "Instant",
        text = "Spear the Clouds deals 7 damage to target creature with flying.",
    ) parsesTo abilities(
        spell(damage(7, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 115.1, 120.3: "that player" is the target player, so only their creatures are dealt damage
    @Test
    fun radiatingLightning() = card(
        name = "Branching Lightning",
        cost = "{3}{R}",
        type = "Instant",
        text = "Branching Lightning deals 3 damage to target player and 1 damage to each creature that player controls.",
    ) parsesTo abilities(
        spell(
            atOnce(damage(3, Recipients(players = Players.Target("player"))),
                damage(1, toObjects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 700.4 (dies), 603.10a, 102.2; CR 111.1 (a Saproling token)
    @Test
    fun slimefootTheStowaway() = card(
        name = "Mossfoot, the Hitchhiker",
        cost = "{1}{B}{G}",
        type = "Legendary Creature — Fungus",
        pt = "2/3",
        text = """
            Whenever a Saproling you control dies, Mossfoot deals 1 damage to each opponent and you gain 1 life.
            {4}: Create a 1/1 green Saproling creature token.
        """,
    ) parsesTo abilities(
        triggered(on(arcanum.api.EventPattern.ZoneChange(and(sub("Saproling"), you), from = Zone.Battlefield, to = Zone.Graveyard)),
            damage(1, eachOpponent), gainLife(1)),
        activated(manaCost("{4}"), create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
    )

    // CR 715.2b; CR 701.21a, 608.2c: "Sacrifice a Mountain. If you do" deals damage only when a Mountain was sacrificed; CR 106.4 (mana added)
    @Test
    fun theFirstEruption() = card(
        name = "The Elder Eruption",
        cost = "{2}{R}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — This Saga deals 1 damage to each creature without flying.
            II — Add {R}{R}.
            III — Sacrifice a Mountain. If you do, this Saga deals 3 damage to each creature.
        """,
    ) parsesTo abilities(
        chapter(1, damage(1, toObjects(Objects.Each(and(creature, not(kw(Keyword.Flying.kind))))))),
        chapter(2, add(ManaKind.Fixed(ManaCost.parse("{R}{R}")!!))),
        chapter(3,
            Step.Choose(Choice.Objects(and(sub("Mountain"), you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"), postBind = "sacrificed")),
            ifThen(Condition.Compare(Value.Count(Objects.Bound("sacrificed")), Comparison.AtLeast, n(1)), damage(3, toObjects(Objects.Each(creature)))),
        ),
    )
}
