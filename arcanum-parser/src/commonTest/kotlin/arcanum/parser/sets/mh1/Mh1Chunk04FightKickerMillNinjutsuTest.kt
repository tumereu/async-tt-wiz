package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 04: fight (a pump only at power 2, a Bear's modal enters trigger), hellbent (a granted tap ability, a combat damage trigger),
 * kicker (a counterspell whose mana value limit rises, unpreventable kicked damage, a kicked draw), mill (replicate, a snow enters trigger,
 * dredge) and ninjutsu (CR 702.49). Invented names, the real oracle text. */
class Mh1Chunk04FightKickerMillNinjutsuTest {
    private val fightReminder = "(Each deals damage equal to its power to the other.)"
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val kicked = Condition.Paid(Keyword.Kicker.Kind, times = 1, of = Objects.Self)
    private val hellbent = Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1))
    private val bear = sub("Bear")
    private val snow = ObjectFilter.Super(Supertype.Snow)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any),
        min = Value.Fixed(1), max = Value.Fixed(1))
    private fun ninjutsu(cost: String) = "Ninjutsu $cost ($cost, Return an unblocked attacker you control to hand: Put this card onto the battlefield from your hand tapped and attacking.)"

    // CR 608.2c (its power checked as the spell resolves), 701.14a (fight)
    @Test
    fun savageSwipe() = card(
        name = "Feral Lunge",
        cost = "{G}",
        type = "Sorcery",
        text = "Target creature you control gets +2/+2 until end of turn if its power is 2. Then it fights target creature you don't control. $fightReminder",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), power(Comparison.Equal, 2)), pump(target("creature"), 2, 2)),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
        ),
    )

    // CR 700.2, 603.3c (a modal triggered ability's mode chosen as it is put on the Stack), 701.14a
    @Test
    fun ayulaQueenAmongBears() = card(
        name = "Ursa, Matron of the Den",
        cost = "{1}{G}",
        type = "Legendary Creature — Bear",
        pt = "2/2",
        text = """
            Whenever another Bear you control enters, choose one —
            • Put two +1/+1 counters on target Bear.
            • Target Bear you control fights target creature you don't control.
        """,
    ) parsesTo abilities(
        modalTriggered(enters(and(another, bear, you)),
            mode(counters(target("Bear"), 2), targets = listOf(slot("Bear", bear))),
            mode(doing(Effect.Fight(target("Bear"), target("creature"))), targets = listOf(slot("Bear", and(bear, you)), slot("creature", and(creature, notYours)))),
        ),
    )

    // CR 207.2c (hellbent is an ability word), 604.2, 613.1f (a granted ability while the condition holds), 115.1
    @Test
    fun bladebackSliver() = card(
        name = "Spinelash Sliver",
        cost = "{1}{R}",
        type = "Creature — Sliver",
        pt = "2/2",
        text = "Hellbent — As long as you have no cards in hand, Sliver creatures you control have \"{T}: This creature deals 1 damage to target player or planeswalker.\"",
    ) parsesTo abilities(
        static(
            has(activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker))),
            affects = Objects.Each(and(sub("Sliver"), creature, you)),
            condition = hellbent,
        ).copy(abilityWord = "Hellbent"),
    )

    // CR 603.4 (intervening "if"), 701.9b (discard at random), 510.2
    @Test
    fun headlessSpecter() = card(
        name = "Hollow-Eyed Specter",
        cost = "{1}{B}{B}",
        type = "Creature — Specter",
        pt = "2/2",
        text = """
            Flying
            Hellbent — Whenever this creature deals combat damage to a player, if you have no cards in hand, that player discards a card at random.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, Step.Do(Effect.Discard(Players.EventPlayer, n(1), ObjectFilter.Any, random = true)),
            interveningIf = hellbent, abilityWord = "Hellbent"),
    )

    // CR 702.33d (kicked: the larger limit replaces the smaller), 608.2c (the mana value checked as it resolves), 701.6a
    @Test
    fun prohibit() = card(
        name = "Curtailment",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Kicker {2} (You may pay an additional {2} as you cast this spell.)
            Counter target spell if its mana value is 2 or less. If this spell was kicked, counter that spell if its mana value is 4 or less instead.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{2}"))),
        spell(
            ifThen(kicked,
                ifThen(Condition.ObjectMatches(target("spell"), manaValue(Comparison.AtMost, 4)), doing(Effect.Counter(objects = target("spell")))),
                otherwise = listOf(ifThen(Condition.ObjectMatches(target("spell"), manaValue(Comparison.AtMost, 2)), doing(Effect.Counter(objects = target("spell")))))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    // CR 702.33d, 615.12 (the kicked damage can't be prevented), 101.6 (this spell can't be countered)
    @Test
    fun urzasRage() = card(
        name = "Thran Fury",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Kicker {8}{R} (You may pay an additional {8}{R} as you cast this spell.)
            This spell can't be countered.
            Thran Fury deals 3 damage to any target. If this spell was kicked, instead it deals 10 damage to that permanent or player and the damage can't be prevented.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{8}{R}"))),
        Ability.Static(listOf(Mechanic.CantBeCountered), affects = Affected.Objects(Objects.Self)),
        spell(
            ifThen(kicked, Step.Do(Effect.DealDamage(toAny, n(10), Objects.Self, cantBePrevented = true)), otherwise = listOf(damage(3, toAny))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 702.33d, 701.8a
    @Test
    fun dismantlingBlow() = card(
        name = "Sundering Strike",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
            Destroy target artifact or enchantment. If this spell was kicked, draw two cards.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{2}{U}"))),
        spell(
            destroy(target("permanent")),
            ifThen(kicked, draw(2)),
            targets = listOf(slot("permanent", or(artifact, enchantment))),
        ),
    )

    // CR 701.17a (mill), 701.24a (shuffle; untargeted, chosen as it resolves, CR 608.2c), 702.56a (replicate)
    @Test
    fun streamOfThought() = card(
        name = "Tide of Memory",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Target player mills four cards. You shuffle up to four cards from your graveyard into your library.
            Replicate {2}{U}{U} (When you cast this spell, copy it for each time you paid its replicate cost. You may choose new targets for the copies.)
        """,
    ) parsesTo abilities(
        spell(
            mill(4, Players.Target("player")),
            Step.Choose(Choice.Objects(inYourGraveyard(cardFilter), n(0), n(4)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Library),
            shuffle,
            targets = listOf(targetPlayer),
        ),
        Keyword.Replicate(manaCost("{2}{U}{U}")),
    )

    // CR 603.2, 608.2d ("you may have target player mill": a may of yours), 701.17a
    @Test
    fun icebergCancrix() = card(
        name = "Floe Crab",
        cost = "{1}{U}",
        type = "Snow Creature — Crab",
        pt = "0/4",
        text = "Whenever another snow permanent you control enters, you may have target player mill two cards.",
    ) parsesTo abilities(
        triggered(enters(and(another, snow, permanentFilter, you)), Step.May(listOf(mill(2, Players.Target("player"))), Players.You), targets = listOf(targetPlayer)),
    )

    // CR 702.52a (dredge), 701.8a
    @Test
    fun shenanigans() = card(
        name = "Tomfoolery",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Destroy target artifact.
            Dredge 1 (If you would draw a card, you may mill a card instead. If you do, return this card from your graveyard to your hand.)
        """,
    ) parsesTo abilities(
        spell(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
        Keyword.Dredge(1),
    )

    // CR 702.49a (ninjutsu), 406.3 (exiled face up), 118.9 + 611.2a (play them without paying their mana costs until end of turn)
    @Test
    fun fallenShinobi() = card(
        name = "Fallen Kagemusha",
        cost = "{3}{U}{B}",
        type = "Creature — Zombie Ninja",
        pt = "5/4",
        text = """
            ${ninjutsu("{2}{U}{B}")}
            Whenever this creature deals combat damage to a player, that player exiles the top two cards of their library. Until end of turn, you may play those cards without paying their mana costs.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{2}{U}{B}")),
        triggered(combatDamageToAPlayer,
            doing(Effect.Move(Objects.LibraryCards(Players.EventPlayer, n(2), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, withoutPaying = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)),
        ),
    )

    // CR 702.49a (ninjutsu puts it onto the battlefield: it enters, CR 603.6a), 702.12 (indestructible)
    @Test
    fun azraSmokeshaper() = card(
        name = "Azra Veilweaver",
        cost = "{3}{B}",
        type = "Creature — Azra Ninja",
        pt = "3/3",
        text = """
            ${ninjutsu("{1}{B}")}
            When this creature enters, target creature you control gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{1}{B}")),
        triggered(entersSelf, gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.49a, 510.2 (each Ninja's combat damage to a player triggers it)
    @Test
    fun ingeniousInfiltrator() = card(
        name = "Crafty Infiltrator",
        cost = "{2}{U}{B}",
        type = "Creature — Vedalken Ninja",
        pt = "2/3",
        text = """
            ${ninjutsu("{U}{B}")}
            Whenever a Ninja you control deals combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{U}{B}")),
        triggered(on(EventPattern.Damage(and(sub("Ninja"), you), RecipientFilter(players = PlayerFilter.Any), combat = true)), draw(1)),
    )

    // CR 702.49a, 707.2 (the token copies this creature's copiable values)
    @Test
    fun mistSyndicateNaga() = card(
        name = "Mistcoil Naga",
        cost = "{2}{U}",
        type = "Creature — Snake Ninja",
        pt = "3/1",
        text = """
            ${ninjutsu("{2}{U}")}
            Whenever this creature deals combat damage to a player, create a token that's a copy of this creature.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{2}{U}")),
        triggered(combatDamageToAPlayer, doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Self), n(1), Players.You))),
    )

    // CR 702.49a, 111.1
    @Test
    fun moonbladeShinobi() = card(
        name = "Moonedge Shinobi",
        cost = "{3}{U}",
        type = "Creature — Human Ninja",
        pt = "3/2",
        text = """
            ${ninjutsu("{2}{U}")}
            Whenever this creature deals combat damage to a player, create a 1/1 blue Illusion creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{2}{U}")),
        triggered(combatDamageToAPlayer, create(creatureToken("Illusion", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying)))),
    )

    // CR 702.49a
    @Test
    fun ninjaOfTheNewMoon() = card(
        name = "Ninja of the Dark Moon",
        cost = "{3}{B}{B}",
        type = "Creature — Spirit Ninja",
        pt = "6/3",
        text = ninjutsu("{3}{B}"),
    ) parsesTo abilities(
        Keyword.Ninjutsu(manaCost("{3}{B}")),
    )
}
