package arcanum.parser.sets.znr

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.Affected
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 08: kicker, part 2. Invented names, the real cards' oracle text. */
class ZnrChunk08KickerPart2Test {
    private val hasP1p1 = ObjectFilter.HasCounter(p1p1, atLeast = 1)
    private fun kickedCounters(amount: Int) = Ability.Static(
        listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(amount))))),
        affects = Affected.Objects(Objects.Self),
        condition = kicked,
    )

    // CR 702.33d
    @Test
    fun studyOfTheDepths() = card(
        name = "Study of the Depths", cost = "{2}{U}", type = "Sorcery",
        text = """
            Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
            Draw two cards. If this spell was kicked, draw three cards instead.
        """,
    ) parsesTo abilities(kicker("{2}{U}"), spell(Step.If(kicked, then = listOf(draw(3)), otherwise = listOf(draw(2)))))

    // CR 702.33d, 614.1c; 702.15 (lifelink), 702.9 (flying)
    @Test
    fun murkwingGloomstalker() = card(
        name = "Murkwing Gloomstalker", cost = "{1}{B}", type = "Creature — Zombie Bat", pt = "1/1",
        text = """
            Kicker {3}{B} (You may pay an additional {3}{B} as you cast this spell.)
            Flying, lifelink
            If this creature was kicked, it enters with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(kicker("{3}{B}"), Keyword.Flying, Keyword.Lifelink, kickedCounters(2))

    // CR 702.33d, 614.1c, 702.19 (trample); a counter-dependent group ability
    @Test
    fun thornbackColony() = card(
        name = "Thornback Colony", cost = "{1}{G}", type = "Creature — Beast", pt = "2/2",
        text = """
            Kicker {2}{G} (You may pay an additional {2}{G} as you cast this spell.)
            If this creature was kicked, it enters with two +1/+1 counters on it.
            Each creature you control with a +1/+1 counter on it has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"), kickedCounters(2),
        static(has(Keyword.Trample), affects = Objects.Each(and(creature, you, hasP1p1))),
    )

    // CR 702.33d
    @Test
    fun intoTheEddy() = card(
        name = "Into the Eddy", cost = "{1}{U}", type = "Instant",
        text = """
            Kicker {1}{U} (You may pay an additional {1}{U} as you cast this spell.)
            Return target nonland permanent to its owner's hand. If this spell was kicked, draw a card.
        """,
    ) parsesTo abilities(
        kicker("{1}{U}"),
        spell(move(target("permanent"), Zone.Hand), Step.If(kicked, then = listOf(draw(1))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 702.33d, 603.4 (intervening "if"), 115.1 ("up to two" targets)
    @Test
    fun dawnstepCleric() = card(
        name = "Dawnstep Cleric", cost = "{W}", type = "Creature — Kor Cleric", pt = "1/1",
        text = """
            Kicker {2}{W} (You may pay an additional {2}{W} as you cast this spell.)
            Flying
            When this creature enters, if it was kicked, tap up to two target creatures.
        """,
    ) parsesTo abilities(
        kicker("{2}{W}"), Keyword.Flying,
        triggered(entersSelf, tapIt(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 2)), interveningIf = kicked),
    )

    // CR 702.33d, 107.1a (half, rounded up), 701.17 (mill), "instead" replaces the eight
    @Test
    fun hollowRoar() = card(
        name = "Hollow Roar", cost = "{1}{U}", type = "Sorcery",
        text = """
            Kicker {3}{U}
            Each opponent mills eight cards. If this spell was kicked, instead each opponent mills half their library, rounded up.
        """,
    ) parsesTo abilities(
        kicker("{3}{U}"),
        spell(Step.If(kicked,
            then = listOf(Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true, steps = listOf(
                Step.Do(Effect.Mill(Players.Bound("opponent"), Value.Half(Value.Count(Objects.Each(
                    and(ObjectFilter.InZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))))), roundUp = true)))))),
            otherwise = listOf(mill(8, Players.Each(PlayerFilter.Opponent))))),
    )

    // CR 702.33d, 611.2a
    @Test
    fun vigorOfTheBanks() = card(
        name = "Vigor of the Banks", cost = "{1}{G}", type = "Instant",
        text = """
            Kicker {2}{G} (You may pay an additional {2}{G} as you cast this spell.)
            Target creature gets +3/+3 until end of turn. If this spell was kicked, that creature gets +5/+5 until end of turn instead.
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"),
        spell(Step.If(kicked, then = listOf(pump(target("creature"), 5, 5)), otherwise = listOf(pump(target("creature"), 3, 3))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.33d, 603.4, 702.15, 702.110
    @Test
    fun gravesoulPriest() = card(
        name = "Gravesoul Priest", cost = "{1}{B}", type = "Creature — Vampire Cleric", pt = "2/1",
        text = """
            Kicker {3}{B} (You may pay an additional {3}{B} as you cast this spell.)
            Lifelink
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature enters, if it was kicked, return target creature card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        kicker("{3}{B}"), Keyword.Lifelink, Keyword.Menace,
        triggered(entersSelf, move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature))), interveningIf = kicked),
    )

    // CR 702.33d
    @Test
    fun cinderSurge() = card(
        name = "Cinder Surge", cost = "{1}{R}", type = "Sorcery",
        text = """
            Kicker {5} (You may pay an additional {5} as you cast this spell.)
            Cinder Surge deals 3 damage to any target. If this spell was kicked, it deals 5 damage instead.
        """,
    ) parsesTo abilities(
        kicker("{5}"),
        spell(Step.If(kicked, then = listOf(damage(5, toAny)), otherwise = listOf(damage(3, toAny))), targets = listOf(anyTarget)),
    )

    // CR 702.33d, 603.4, 611.2a
    @Test
    fun pyrefieldRider() = card(
        name = "Pyrefield Rider", cost = "{3}{R}", type = "Creature — Human Warrior", pt = "4/3",
        text = """
            Kicker {1}{R} (You may pay an additional {1}{R} as you cast this spell.)
            When this creature enters, if it was kicked, it gains haste until end of turn.
        """,
    ) parsesTo abilities(
        kicker("{1}{R}"),
        triggered(entersSelf, gains(Objects.EventObject(arcanum.api.EventRole.After), Keyword.Haste), interveningIf = kicked),
    )

    // CR 702.33d, 603.7 (delayed trigger), 707.10c (new targets); "twice" replaces the single copy
    @Test
    fun tidecallerMage() = card(
        name = "Tidecaller Mage", cost = "{1}{U}", type = "Creature — Human Wizard", pt = "2/1",
        text = """
            Kicker {4}{U}
            When this creature enters, copy the next instant or sorcery spell with mana value 2 or less you cast this turn when you cast it. If this creature was kicked, copy that spell twice instead. You may choose new targets for the copies.
        """,
    ) parsesTo abilities(
        kicker("{4}{U}"),
        arcanum.parser.cube.whenThisEnters(
            Step.If(
                condition = kicked,
                then = listOf(copyNextCheapSpell(Step.Repeat(Value.Fixed(2), listOf(copyIt)))),
                otherwise = listOf(copyNextCheapSpell(copyIt)),
            ),
        ),
    )

    private val copyIt = Step.Do(Effect.CopySpell(Objects.EventObject(role = arcanum.api.EventRole.Object), newTargets = true, controller = Players.You))

    private fun copyNextCheapSpell(step: Step) = Step.Do(Effect.CreateDelayedTrigger(
        trigger = arcanum.api.Trigger.On(EventPattern.Cast(
            spell = and(or(instant, sorcery), spellFilter, manaValue(Comparison.AtMost, 2)),
            by = PlayerFilter.You,
        )),
        instructions = arcanum.api.Instructions(steps = listOf(step)),
        duration = arcanum.api.Duration.EndOfTurn,
    ))

    // CR 702.33d, 603.4, 614.1c, 603.4 (an intervening "if" on a beginning-of-end-step trigger)
    @Test
    fun skyhornCharger() = card(
        name = "Skyhorn Charger", cost = "{1}{R}{R}", type = "Creature — Giant Warrior", pt = "4/3",
        text = """
            Kicker {2}
            Trample, haste
            If this creature was kicked, it enters with a +1/+1 counter on it.
            At the beginning of your end step, if this creature doesn't have a +1/+1 counter on it, return it to its owner's hand.
        """,
    ) parsesTo abilities(
        kicker("{2}"), Keyword.Trample, Keyword.Haste, kickedCounters(1),
        triggered(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.You)), move(Objects.Self, Zone.Hand),
            interveningIf = Condition.Not(Condition.ObjectMatches(Objects.Self, hasP1p1))),
    )

    // CR 702.33d, 611.2a, 702.11 (hexproof)
    @Test
    fun wardShell() = card(
        name = "Ward Shell", cost = "{U}", type = "Instant",
        text = """
            Kicker {1} (You may pay an additional {1} as you cast this spell.)
            Target creature you control gets +0/+3 until end of turn. If this spell was kicked, that creature also gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        """,
    ) parsesTo abilities(
        kicker("{1}"),
        spell(pump(target("creature"), 0, 3), Step.If(kicked, then = listOf(gains(target("creature"), Keyword.Hexproof))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.33d, 614.1c, 702.9, 702.3 (defender), 508.1a (attack despite defender)
    @Test
    fun vaultguardSentinel() = card(
        name = "Vaultguard Sentinel", cost = "{3}", type = "Artifact Creature — Gargoyle", pt = "2/3",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Flying, defender
            If this creature was kicked, it enters with two +1/+1 counters on it.
            As long as this creature has a +1/+1 counter on it, it can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        kicker("{4}"), Keyword.Flying, Keyword.Defender, kickedCounters(2),
        static(Mechanic.CanAttackDespiteDefender, condition = Condition.ObjectMatches(Objects.Self, hasP1p1)),
    )

    // CR 702.33d, 603.4, 509.1c (a requirement on every creature able to block the target)
    @Test
    fun tanglerootMage() = card(
        name = "Tangleroot Mage", cost = "{2}{G}", type = "Creature — Elf Wizard", pt = "2/3",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            When this creature enters, if it was kicked, all creatures able to block target creature this turn do so.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        triggered(entersSelf, untilEndOfTurn(Objects.Each(creature), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))),
            targets = listOf(slot("creature", creature)), interveningIf = kicked),
    )

    // CR 702.33d, 603.4
    @Test
    fun ebbtideScholar() = card(
        name = "Ebbtide Scholar", cost = "{1}{U}", type = "Creature — Merfolk Wizard", pt = "2/1",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            When this creature enters, if it was kicked, return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)))), interveningIf = kicked),
    )

    // CR 702.33d, 107.3m (X of a kicker), 702.33c (X can't be 0), 613.1b, 701.3 (attach)
    @Test
    fun cloudthiefDiver() = card(
        name = "Cloudthief Diver", cost = "{1}{U}", type = "Creature — Merfolk Rogue", pt = "2/1",
        text = """
            Kicker {X}. X can't be 0. (You may pay an additional {X} as you cast this spell.)
            Flying
            When this creature enters, if it was kicked, gain control of target artifact with mana value X or less. If that artifact is an Equipment, attach it to this creature.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{X}"))),
        Ability.Static(listOf(Mechanic.XAtLeast(1)), affects = Affected.Objects(Objects.Self)),
        Keyword.Flying,
        arcanum.parser.cube.whenThisEnters(
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(Objects.Target("artifact")),
                arcanum.api.Duration.Indefinitely)),
            Step.If(Condition.ObjectMatches(Objects.Target("artifact"), equipment),
                then = listOf(Step.Do(Effect.Attach(Objects.Target("artifact"), to = Recipients(objects = Objects.Self))))),
            targets = listOf(slot("artifact", and(artifact, ObjectFilter.ManaValue(Comparison.AtMost, Value.CastX(of = Objects.Self))))),
            interveningIf = kicked,
        ),
    )

    // CR 702.33d, 701.23, 122.1; the search puts both lands tapped, then the kicked part follows the shuffle
    @Test
    fun thicketSurge() = card(
        name = "Thicket Surge", cost = "{3}{G}", type = "Sorcery",
        text = """
            Kicker {4} (You may pay an additional {4} as you cast this spell.)
            Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle. If this spell was kicked, put two +1/+1 counters on each creature you control.
        """,
    ) parsesTo abilities(
        kicker("{4}"),
        spell(search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle,
            Step.If(kicked, then = listOf(counters(Objects.Each(creatureYouControl), 2)))),
    )
}
