package arcanum.parser.sets.m14

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 07: damage, destroying, discarding, drawing and gaining life. */
class M14Chunk07DamageDestroyDiscardDrawLifeTest {
    private val x: Value = Value.Announced("X")
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker",
        TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))
    private val tappedZombie = doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(1), Players.You, tapped = true))

    // CR 602.1a, 115.4
    @Test
    fun volleyOfUnderlings() = card(
        name = "Volley of Underlings",
        cost = "{R}",
        type = "Enchantment",
        text = "{R}, Sacrifice a creature: This enchantment deals 1 damage to any target.",
    ) parsesTo abilities(
        activated(cost(mana("{R}"), sacrificeA(creature)), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 106.12a, 605.1b: it deals damage, so it uses the Stack; "that player" is the one who tapped the land
    @Test
    fun smolderingSoil() = card(
        name = "Smoldering Soil",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever a player taps a nonbasic land for mana, this enchantment deals 1 damage to that player.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(and(not(ObjectFilter.Super(Supertype.Basic)), land), forMana = true)),
            damage(1, Recipients(players = Players.EventPlayer))),
    )

    // CR 120.4, 608.2h: one event; that creature's controller as the spell resolves
    @Test
    fun kessasFury() = card(
        name = "Kessa's Fury",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = "Kessa's Fury deals 4 damage to target creature and 2 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(atOnce(damage(4, toObjects(target("creature"))), damage(2, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 115.1, 120.3a, 120.3c
    @Test
    fun magmaCleaver() = card(
        name = "Magma Cleaver",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Magma Cleaver deals 5 damage to target player or planeswalker.",
    ) parsesTo abilities(
        spell(damage(5, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 603.6a, 608.2k: "it" is the Dragon that entered, this one or another, and that Dragon deals the damage; X is counted as it resolves
    @Test
    fun terrorOfValdrun() = card(
        name = "Terror of Valdrun",
        cost = "{2}{R}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever this creature or another Dragon you control enters, it deals X damage to any target, where X is the number of Dragons you control.
            {R}: This creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Dragon"), you))),
            damage(count(and(sub("Dragon"), you)), toAny, source = Objects.EventObject(EventRole.After)), targets = listOf(anyTarget)),
        activated(manaCost("{R}"), pump(Objects.Self, 1, 0)),
    )

    // CR 107.3a, 120.4
    @Test
    fun skyshearGale() = card(
        name = "Skyshear Gale",
        cost = "{X}{G}",
        type = "Instant",
        text = "Skyshear Gale deals X damage to each creature with flying.",
    ) parsesTo abilities(
        spell(damage(x, toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind))))), announced = listOf("X")),
    )

    // CR 701.8a, 110.4: any permanent that isn't a creature, lands included
    @Test
    fun briarcrush() = card(
        name = "Briarcrush",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = "Destroy target noncreature permanent.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter)))),
    )

    // CR 105.2
    @Test
    fun dirgeBlade() = card(
        name = "Dirge Blade",
        cost = "{1}{B}",
        type = "Instant",
        text = "Destroy target nonblack creature.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(not(ObjectFilter.OfColor(ColorRef.Literal(Color.Black))), creature)))),
    )

    // CR 603.5: the target is chosen as the trigger goes on the Stack, the "may" as it resolves
    @Test
    fun bonemasherGiant() = card(
        name = "Bonemasher Giant",
        cost = "{5}{R}{R}",
        type = "Creature — Giant",
        pt = "4/4",
        text = "When this creature enters, you may destroy target creature with toughness 2 or less.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(destroy(target("creature"))), Players.You),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Toughness(Comparison.AtMost, n(2)))))),
    )

    // CR 605.1a: a spell that adds mana isn't a mana ability
    @Test
    fun litanyOfGore() = card(
        name = "Litany of Gore",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature. Add {B}{B}{B}.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}{B}{B}")!!)), Players.You)), targets = listOf(slot("creature", creature))),
    )

    // CR 510.2, 603.2: the player dealt the damage discards; you create the token
    @Test
    fun velirasRavager() = card(
        name = "Velira's Ravager",
        cost = "{2}{B}{B}",
        type = "Creature — Zombie",
        pt = "4/3",
        text = """
            Deathtouch
            Whenever this creature deals combat damage to a player, that player discards a card and you create a tapped 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(combatDamageToAPlayer, discard(1, players = Players.EventPlayer), tappedZombie),
    )

    // CR 118.12: the draw only follows a card discarded
    @Test
    fun athenaeumMarauder() = card(
        name = "Athenaeum Marauder",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = """
            Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
            Whenever this creature deals combat damage to a player, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        triggered(combatDamageToAPlayer,
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 603.10a
    @Test
    fun grimAugury() = card(
        name = "Grim Augury",
        cost = "{B}{B}{B}",
        type = "Enchantment",
        text = "Whenever a creature you control dies, you draw a card and you lose 1 life.",
    ) parsesTo abilities(
        triggered(dies(creatureYouControl), draw(1), loseLife(1)),
    )

    // CR 602.1a
    @Test
    fun dappledBoar() = card(
        name = "Dappled Boar",
        cost = "{2}{G}",
        type = "Creature — Boar",
        pt = "2/2",
        text = "Sacrifice this creature: You gain 4 life.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), gainLife(4)),
    )

    // CR 201.2 (any creature of that name), 119.3: the life lost by all opponents together
    @Test
    fun seethingCauldron() = card(
        name = "Seething Cauldron",
        cost = "{2}",
        type = "Artifact",
        text = """
            {1}, {T}, Sacrifice a creature: You gain 4 life.
            {1}, {T}, Sacrifice a creature named Pustulent Eft: Each opponent loses 4 life. You gain life equal to the life lost this way.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, sacrificeA(creature)), gainLife(4)),
        activated(cost(mana("{1}"), tap, sacrificeA(and(creature, ObjectFilter.Named("Pustulent Eft")))),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(4), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )

    // CR 608.2h: every creature on the battlefield, whoever controls it, as the spell resolves
    @Test
    fun convocationOfHope() = card(
        name = "Convocation of Hope",
        cost = "{3}{W}",
        type = "Instant",
        text = "Target player gains 2 life for each creature on the battlefield.",
    ) parsesTo abilities(
        spell(doing(Effect.GainLife(Players.Target("player"), Value.Times(count(creature), 2))), targets = listOf(targetPlayer)),
    )

    // CR 602.1a, 119.4
    @Test
    fun barterOutpost() = card(
        name = "Barter Outpost",
        cost = "{4}",
        type = "Artifact",
        text = """
            {1}, {T}, Discard a card: You gain 4 life.
            {1}, {T}, Pay 1 life: Create a 0/1 white Goat creature token.
            {1}, {T}, Sacrifice a creature: Return target artifact card from your graveyard to your hand.
            {1}, {T}, Sacrifice an artifact: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, discardACard), gainLife(4)),
        activated(cost(mana("{1}"), tap, CostPart.PayLife(n(1))), create(creatureToken("Goat", listOf(Color.White), 0, 1))),
        activated(cost(mana("{1}"), tap, sacrificeA(creature)), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
        activated(cost(mana("{1}"), tap, sacrificeA(artifact)), draw(1)),
    )
}
