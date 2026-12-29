package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 10: damage, destroying, discarding, untapping, drawing and gaining life. */
class OriChunk10DamageDestroyDrawLifeTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    // CR 601.2d: divided as the spell is cast, at least 1 to each target
    @Test
    fun volleyOfThornshot() = card(
        name = "Volley of Thornshot",
        cost = "{G}",
        type = "Instant",
        text = "Volley of Thornshot deals 3 damage divided as you choose among one, two, or three target creatures with flying.",
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(and(creature, kw(Keyword.Flying.kind))), min = n(1), max = n(3), divided = n(3))),
        ),
    )

    // CR 700.2, 603.3c: the mode is chosen as the ability is put onto the stack, each only once
    @Test
    fun pactOfFourDebts() = card(
        name = "Pact of Four Debts",
        cost = "{2}{B}{B}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, choose one that hasn't been chosen —
            • This enchantment deals 4 damage to any target and you gain 4 life.
            • Target opponent discards two cards.
            • Draw two cards.
            • You lose the game.
        """,
    ) parsesTo abilities(
        Ability.Triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Instructions(modes = modes(
            mode(damage(4, toAny), gainLife(4), targets = listOf(anyTarget)),
            mode(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
            mode(draw(2)),
            mode(doing(Effect.LoseGame(Players.You))),
            onlyUnchosen = true,
        ))),
    )

    // CR 118.3, 701.26a: a cost taps only untapped permanents of its payer, so the cost's filter names neither (audit false alarm, played
    // in the scenarios)
    @Test
    fun cogworkAetherLattice() = card(
        name = "Cogwork Aether Lattice",
        cost = "{2}{R}",
        type = "Enchantment",
        text = "Tap two untapped artifacts you control: This enchantment deals 1 damage to any target.",
    ) parsesTo abilities(
        activated(cost(CostPart.TapObjects(CostObjects.Choose(artifact, count = n(2)))), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 603.6a, 608.2h: the artifacts are counted as it resolves
    @Test
    fun hermitGearwright() = card(
        name = "Hermit Gearwright",
        cost = "{2}{U}{R}",
        type = "Creature — Human Artificer",
        pt = "2/3",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            When this creature enters, you may have it deal damage to target creature equal to the number of artifacts you control.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf, Step.May(listOf(damage(count(and(artifact, you)), toObjects(target("creature")))), Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 120.3a, 120.3c
    @Test
    fun cinderbackRambler() = card(
        name = "Cinderback Rambler",
        cost = "{5}{R}",
        type = "Creature — Elemental",
        pt = "6/4",
        text = "{2}{R}: This creature deals 1 damage to target player or planeswalker.",
    ) parsesTo abilities(
        activated(manaCost("{2}{R}"), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(
            TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 701.8a, 701.19c (can't be regenerated), 115.6 (up to one target)
    @Test
    fun grimReclaiming() = card(
        name = "Grim Reclaiming",
        cost = "{4}{B}",
        type = "Instant",
        text = "Destroy target non-Zombie creature. It can't be regenerated. Return up to one target Zombie card from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(target("creature"), noRegeneration = true)),
            move(target("cards"), Zone.Hand),
            targets = listOf(slot("creature", and(not(sub("Zombie")), creature)), slot("cards", inYourGraveyard(sub("Zombie")), min = 0)),
        ),
    )

    // CR 603.6a, 701.8a
    @Test
    fun illuminedPenitent() = card(
        name = "Illumined Penitent",
        cost = "{1}{W}",
        type = "Creature — Cat Monk",
        pt = "1/1",
        text = "When this creature enters, you may destroy target enchantment.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(destroy(target("enchantment"))), Players.You), targets = listOf(slot("enchantment", enchantment))),
    )

    // CR 700.4, 701.9a
    @Test
    fun bridgeshadeMystic() = card(
        name = "Bridgeshade Mystic",
        cost = "{2}{B}",
        type = "Creature — Elf Shaman",
        pt = "3/1",
        text = "When this creature dies, target opponent discards a card.",
    ) parsesTo abilities(
        triggered(diesSelf, discard(1, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // CR 502.3, 508.1m, 508.5 (defending player)
    @Test
    fun tollgateColossus() = card(
        name = "Tollgate Colossus",
        cost = "{7}",
        type = "Artifact Creature — Golem",
        pt = "7/7",
        text = """
            This creature doesn't untap during your untap step.
            {7}: Untap this creature.
            Whenever this creature attacks, it deals 7 damage to target creature defending player controls.
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        activated(manaCost("{7}"), untapIt(Objects.Self)),
        triggered(attacksSelf, damage(7, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // CR 508.1c, 509.1b
    @Test
    fun stillwaterPhial() = card(
        name = "Stillwater Phial",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, draw a card.
            {1}, {T}, Sacrifice this artifact: Target creature can't attack or block this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        activated(cost(mana("{1}"), tap, sacrificeSelf),
            untilEndOfTurn(target("creature"), Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 504.1, 701.9a: the discard names the objects, every card in the hand; its count isn't used then (audit false alarm, played in the
    // scenarios)
    @Test
    fun graspingWyrm() = card(
        name = "Grasping Wyrm",
        cost = "{2}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            At the beginning of your draw step, draw an additional card.
            At the beginning of your end step, discard your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Draw, PlayerFilter.You), draw(1)),
        triggered(yourEndStep, doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any,
            objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
    )

    // CR 603.4, 201.2
    @Test
    fun gossamerSneak() = card(
        name = "Gossamer Sneak",
        cost = "{U}",
        type = "Creature — Faerie Rogue",
        pt = "1/1",
        text = """
            Flying
            When this creature enters, if you control another creature named Gossamer Sneak, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, draw(1), interveningIf = Condition.Exists(and(another, creature, ObjectFilter.Named("Gossamer Sneak"), you), 1)),
    )

    // CR 700.4, 121.1
    @Test
    fun runeCutAttendant() = card(
        name = "Rune-Cut Attendant",
        cost = "{2}",
        type = "Artifact Creature — Construct",
        pt = "2/2",
        text = "When this creature dies, each player draws a card.",
    ) parsesTo abilities(
        triggered(diesSelf, draw(1, Players.Each(PlayerFilter.Any))),
    )

    // CR 119.3, 201.2
    @Test
    fun clericOfTheLeadingOrder() = card(
        name = "Cleric of the Leading Order",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = "When this creature enters, you gain 2 life for each creature you control named Cleric of the Leading Order.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You,
            Value.Times(count(and(creature, you, ObjectFilter.Named("Cleric of the Leading Order"))), 2)))),
    )

    // CR 119.3, 121.1, 608.2c: one spell ability, in the order written
    @Test
    fun mendingPalms() = card(
        name = "Mending Palms",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Target player gains 4 life.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gainLife(4, Players.Target("player")), draw(1), targets = listOf(targetPlayer)),
    )
}
