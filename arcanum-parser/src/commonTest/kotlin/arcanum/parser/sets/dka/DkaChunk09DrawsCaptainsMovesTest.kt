package arcanum.parser.sets.dka

import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.Choice
import arcanum.api.CopyException
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** DKA chunk 09: discarding, drawing and gaining life by the graveyard, the captains of a creature type, moves between zones, counters, removal
 * from combat, searching, tapping and untapping. */
class DkaChunk09DrawsCaptainsMovesTest {
    private val human = sub("Human")
    private val creatureSlot = slot("creature", creature)
    private val mayTapTarget = Step.May(listOf(tapIt(target("creature"))), Players.You)

    /** "Other [type] creatures you control" */
    private fun others(type: String) = Objects.Each(and(another, sub(type), creature, you))

    // ---- Discarding, drawing, gaining life

    // CR 700.4, 701.9b
    @Test
    fun gutterCat() = card(
        name = "Gutter Cat",
        cost = "{1}{B}",
        type = "Creature — Zombie Cat",
        pt = "1/1",
        text = "When this creature dies, target opponent discards a card at random.",
    ) parsesTo abilities(
        triggered(diesSelf, doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, random = true)), targets = listOf(targetOpponent)),
    )

    // CR 121.1, 608.2h
    @Test
    fun harvestOfTheDead() = card(
        name = "Harvest of the Dead",
        cost = "{5}{G}",
        type = "Sorcery",
        text = "Draw a card for each creature card in your graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, count(inYourGraveyard(creature))))),
    )

    // CR 601.2a, 601.2i: your own graveyard (a card is in its owner's, CR 400.3)
    @Test
    fun whispersFromTheCrypt() = card(
        name = "Whispers from the Crypt",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Whenever you cast a spell from your graveyard, draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(ObjectFilter.OwnedBy(PlayerFilter.You), PlayerFilter.You, from = Zone.Graveyard)), draw(1)),
    )

    // CR 119.3, 608.2c (the life is counted before the graveyard is shuffled away), 701.24a
    @Test
    fun radianceOfTheFallen() = card(
        name = "Radiance of the Fallen",
        cost = "{7}{W}",
        type = "Sorcery",
        text = "You gain 2 life for each card in your graveyard, then shuffle your graveyard into your library.",
    ) parsesTo abilities(
        spell(
            doing(Effect.GainLife(Players.You, Value.Times(count(inYourGraveyard(cardFilter)), 2))),
            move(Objects.Each(ObjectFilter.And(yourGraveyard)), Zone.Library),
            shuffle,
        ),
    )

    // ---- Landwalk and the captains

    // CR 702.14c
    @Test
    fun briarwoodDryad() = card(
        name = "Briarwood Dryad",
        cost = "{1}{G}",
        type = "Creature — Dryad",
        pt = "2/2",
        text = "Forestwalk (This creature can't be blocked as long as defending player controls a Forest.)",
    ) parsesTo abilities(
        Keyword.Landwalk(sub("Forest"), "Forestwalk"),
    )

    // CR 613.4c, 700.4, 603.3d
    @Test
    fun gravetideCaptain() = card(
        name = "Gravetide Captain",
        cost = "{1}{U}{B}",
        type = "Creature — Zombie Soldier",
        pt = "2/2",
        text = """
            Deathtouch
            Other Zombie creatures you control get +1/+1.
            Whenever another Zombie you control dies, target opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(pt(1, 1), affects = others("Zombie")),
        triggered(dies(and(another, sub("Zombie"), you)), loseLife(1, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // CR 613.1f, 613.4c: one ability, applied in two layers
    @Test
    fun mistveilCaptain() = card(
        name = "Mistveil Captain",
        cost = "{1}{W}{U}",
        type = "Creature — Spirit Soldier",
        pt = "2/2",
        text = """
            Flying
            Other Spirit creatures you control get +1/+1 and have hexproof. (They can't be the targets of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 1), has(Keyword.Hexproof), affects = others("Spirit")),
    )

    // CR 613.1f, 613.4c
    @Test
    fun bloodcrestCaptain() = card(
        name = "Bloodcrest Captain",
        cost = "{1}{B}{R}",
        type = "Creature — Vampire Soldier",
        pt = "2/2",
        text = """
            First strike
            Other Vampire creatures you control get +1/+1 and have first strike.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(pt(1, 1), has(Keyword.FirstStrike), affects = others("Vampire")),
    )

    // ---- Moves between zones

    // CR 608.2d (the damaged player chooses the card), 400.7, 611.2a (the permission has no end but the card leaving exile), 701.19a
    @Test
    fun duskbornThief() = card(
        name = "Duskborn Thief",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire Wizard",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, that player exiles a card from their hand. You may play that card for as long as it remains exiled.
            Sacrifice a Human: Regenerate this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.EventPlayer))), n(1), n(1)),
                bind = "chosen", chooser = Players.EventPlayer),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely))),
        activated(cost(sacrificeA(human)), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 115.6, 401.4, 121.1
    @Test
    fun gravecallAtMidnight() = card(
        name = "Gravecall at Midnight",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Put any number of target creature cards from your graveyard on top of your library.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Library, position = 0), draw(1),
            targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = null))),
    )

    // CR 607.2a: both exiles are linked to the last ability; CR 110.2a
    @Test
    fun vaultOfSilverChains() = card(
        name = "Vault of Silver Chains",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            {1}, {T}: Exile target creature you control.
            {7}, {T}: Exile target creature you don't control.
            When Vault of Silver Chains is put into a graveyard from the battlefield, return all cards exiled with it to the battlefield under their owners' control.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), move(target("creature"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("creature", creatureYouControl))),
        activated(cost(mana("{7}"), tap), move(target("creature"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
        triggered(diesSelf, move(Objects.Remembered("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Remembered("exiled")))),
    )

    // CR 603.3d, 118.12, 707.2, 707.9b, 603.7c: the token is what is exiled later, not the card
    @Test
    fun midnightSitting() = card(
        name = "Midnight Sitting",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = "At the beginning of each upkeep, you may exile target creature card from your graveyard. If you do, create a token that's a copy of that card, except it's a Spirit in addition to its other types. Exile it at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(eachUpkeep,
            Step.Pay(steps = listOf(move(target("card"), Zone.Exile, postBind = "exiled")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                create(TokenSpec.CopyOf(Objects.Bound("exiled"), listOf(
                    CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Spirit")))))), bind = "token"),
                delayed(nextEndStep, move(Objects.Bound("token"), Zone.Exile))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 115.1, 400.1: any player's graveyard
    @Test
    fun barrowHeretic() = card(
        name = "Barrow Heretic",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "{T}: Exile target creature card from a graveyard.",
    ) parsesTo abilities(
        activated(cost(tap), move(target("card"), Zone.Exile, postBind = "exiled"),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 608.2c (in that order), 701.8a: every Human permanent, whoever controls it
    @Test
    fun risingOfTheBarrows() = card(
        name = "Rising of the Barrows",
        cost = "{3}{B}{B}{B}",
        type = "Sorcery",
        text = "Return all Zombie creature cards from your graveyard to the battlefield tapped, then destroy all Humans.",
    ) parsesTo abilities(
        spell(
            move(Objects.Each(inYourGraveyard(sub("Zombie"), creature)), Zone.Battlefield, tapped = true),
            destroy(Objects.Each(human)),
        ),
    )

    // ---- Counters

    // Audit (unsure): false alarm: only a permanent its payer controls can be sacrificed (CR 701.21a), so the cost names no controller; played in
    // DkaChunk09DrawsCaptainsMovesScenariosTest
    // CR 602.1a, 701.21a, 122.1
    @Test
    fun howlingOutcast() = card(
        name = "Howling Outcast",
        cost = "{1}{G}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = "{1}{G}, Sacrifice a Human: Put two +1/+1 counters on target creature.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), sacrificeA(human)), counters(target("creature"), 2), targets = listOf(creatureSlot)),
    )

    // CR 702.4a, 510.2
    @Test
    fun redmoonBlademaster() = card(
        name = "Redmoon Blademaster",
        cost = "{1}{R}{R}",
        type = "Creature — Vampire Warrior",
        pt = "1/1",
        text = """
            Double strike (This creature deals both first-strike and regular combat damage.)
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(combatDamageToAPlayer, counters(Objects.Self, 1)),
    )

    // CR 702.12b, 508.3a, 603.10a
    @Test
    fun barrowGluttonOoze() = card(
        name = "Barrow-Glutton Ooze",
        cost = "{G}{G}{G}",
        type = "Creature — Ooze",
        pt = "1/1",
        text = """
            Indestructible (Damage and effects that say "destroy" don't destroy this creature.)
            Whenever this creature attacks, put a +1/+1 counter on it.
            Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        triggered(attacksSelf, counters(Objects.Self, 1)),
        triggered(dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object))),
            counters(Objects.Self, 1)),
    )

    // ---- Combat, searching, tapping and untapping

    // CR 702.8a, 506.4
    @Test
    fun hollowfenSpirit() = card(
        name = "Hollowfen Spirit",
        cost = "{3}{W}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Flying
            When this creature enters, remove target attacking or blocking creature from combat.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf, doing(Effect.RemoveFromCombat(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
    )

    // CR 701.23a, 701.24a
    @Test
    fun dawnpathElk() = card(
        name = "Dawnpath Elk",
        cost = "{1}{G}",
        type = "Creature — Elk",
        pt = "2/2",
        text = "{G}, Sacrifice this creature: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{G}"), sacrificeSelf), search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 502.3, 611.2b
    @Test
    fun oublietteGeists() = card(
        name = "Oubliette Geists",
        cost = "{2}{U}{U}",
        type = "Creature — Spirit",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's untap step for as long as you control this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 608.2d: whether to, and which of the two, as it resolves
    @Test
    fun wispOfTheBreath() = card(
        name = "Wisp of the Breath",
        cost = "{2}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flying
            {U}, {T}: You may tap or untap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{U}"), tap),
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("creature")), otherwise = listOf(untapIt(target("creature"))))), Players.You),
            targets = listOf(creatureSlot)),
    )

    // CR 603.3d, 603.5
    @Test
    fun wispOfTheFog() = card(
        name = "Wisp of the Fog",
        cost = "{2}{W}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flying
            When this creature enters, you may tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, mayTapTarget, targets = listOf(creatureSlot)),
    )

    // CR 508.3a, 603.5
    @Test
    fun wispOfTheAshes() = card(
        name = "Wisp of the Ashes",
        cost = "{1}{W}",
        type = "Creature — Spirit",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature attacks, you may tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, mayTapTarget, targets = listOf(creatureSlot)),
    )

    // CR 603.6a: any player's creature
    @Test
    fun vigilGuard() = card(
        name = "Vigil Guard",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = "Whenever another creature enters, untap this creature.",
    ) parsesTo abilities(
        triggered(enters(and(another, creature)), untapIt(Objects.Self)),
    )
}
