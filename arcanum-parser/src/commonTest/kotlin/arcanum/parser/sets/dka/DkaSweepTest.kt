package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Doubled
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertTrue

/** Dark Ascension's sweep: sibling wordings of the set's parser rules, where "that creature", "other", "this way", "those creatures" or a trailing sentence could be
 * taken for the wrong thing. The cards and their texts are invented, merged from real templates. */
class DkaSweepTest {
    private val anInstantOrSorcery = or(instant, sorcery)
    private val fiveOrLessLife = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtMost, n(5))
    private val castFromGraveyard = Condition.CastFrom(Zone.Graveyard, Objects.Self)
    private val attacked = Objects.EventObject(EventRole.Object)
    private val entered = Objects.EventObject(EventRole.After)
    private val equippedAttacks = on(EventPattern.Attack(ObjectFilter.Is(equipped)))
    private val unattach = doing(Effect.Unattach(Objects.Self))

    private fun isUnread(card: OracleCard) = assertTrue(OracleParser.parse(card).abilities.any { it is Ability.Unparsed }, card.name)

    // ---- "That creature" after a sentence about this permanent

    // CR 608.2c: after "unattach this Equipment", "that creature" is still the one that attacked
    @Test
    fun thatCreatureAfterUnattachingIsTheOneThatAttacked() {
        card("Dka Sweep Tether", "{2}", "Artifact — Equipment",
            "Whenever equipped creature attacks, unattach this Equipment. Put a +1/+1 counter on that creature.\nEquip {1}",
        ) parsesTo abilities(triggered(equippedAttacks, unattach, counters(attacked)), equip("{1}"))
        card("Dka Sweep Leash", "{2}", "Artifact — Equipment",
            "Whenever equipped creature attacks, unattach this Equipment. Untap that creature.\nEquip {1}",
        ) parsesTo abilities(triggered(equippedAttacks, unattach, untapIt(attacked)), equip("{1}"))
        card("Dka Sweep Harness", "{2}", "Artifact — Equipment",
            "Whenever equipped creature attacks, unattach this Equipment. That creature gets +2/+0 until end of turn.\nEquip {1}",
        ) parsesTo abilities(triggered(equippedAttacks, unattach, pump(attacked, 2, 0)), equip("{1}"))
    }

    // CR 608.2c: and after a counter was put on this creature, "that creature" is still the one that entered
    @Test
    fun thatCreatureAfterACounterOnThisOneIsTheOneThatEntered() {
        val anotherEnters = enters(and(another, creature, you))
        card("Dka Sweep Nurse", "{2}{G}", "Creature — Human",
            "Whenever another creature you control enters, put a +1/+1 counter on this creature. Double the number of each kind of counter on that creature.", "2/2",
        ) parsesTo abilities(triggered(anotherEnters, counters(Objects.Self), doing(Effect.Action(KeywordAction.Double(Doubled.Counters(entered, null))))))
        card("Dka Sweep Beguiler", "{2}{U}", "Creature — Human",
            "Whenever another creature enters, put a +1/+1 counter on this creature. Gain control of that creature until end of turn.", "2/2",
        ) parsesTo abilities(triggered(enters(and(another, creature)), counters(Objects.Self), untilEndOfTurn(entered, Mechanic.ControlledBy(Players.You))))
    }

    // CR 608.2c: in a trigger on this creature itself "that creature" is the one exiled before, and so is the exiled card returned later
    @Test
    fun thatCreatureInATriggerOnThisOneIsTheOneExiled() {
        val read = OracleParser.parse(card("Dka Sweep Borrower", "{2}{U}", "Creature — Shapeshifter",
            "Whenever this creature attacks, you may exile another target nontoken creature. If you do, this creature becomes a copy of that creature until end of turn. " +
                "Return the exiled card to the battlefield under its owner's control at the beginning of the next end step.", "1/1"))
        val ability = read.abilities.single()
        assertTrue(ability is Ability.Triggered && "EventObject" !in ability.instructions.toString(), "$ability")
    }

    // ---- "Other" beside enchanted or equipped creature

    private fun sharing(quality: SharedQuality) = ObjectFilter.Shares(quality, enchanted)
    private val otherThanAttached = not(ObjectFilter.Is(enchanted))

    // CR 109.5, 303.4: "other" in a sentence about enchanted creature leaves out that creature, not the Aura
    @Test
    fun otherCreaturesSharingWithEnchantedCreatureLeaveItOut() {
        val aura = "Enchantment — Aura"
        card("Dka Sweep Blight", "{1}{B}", aura, "Enchant creature\nEach other creature that shares a creature type with enchanted creature gets -1/-1.",
        ) parsesTo abilities(enchant(creature), static(pt(-1, -1), affects = Objects.Each(and(otherThanAttached, creature, sharing(SharedQuality.CreatureType)))))
        card("Dka Sweep Kinship", "{1}{G}", aura, "Enchant creature\nWhenever another creature that shares a creature type with enchanted creature enters, draw a card.",
        ) parsesTo abilities(enchant(creature), triggered(enters(and(otherThanAttached, creature, sharing(SharedQuality.CreatureType))), draw(1)))
        card("Dka Sweep Prism", "{2}", "Artifact — Equipment", "{1}: Tap another target creature that shares a color with equipped creature.\nEquip {1}",
        ).let { read ->
            val slot = (OracleParser.parse(read).abilities.first() as Ability.Activated).instructions.targets.single()
            assertTrue("$otherThanAttached" in slot.toString(), slot.toString())
        }
    }

    // CR 109.5: "another creature … with this creature" still leaves out this creature
    @Test
    fun anotherCreatureSharingWithThisCreatureLeavesThisOneOut() = card("Dka Sweep Elder", "{1}{G}", "Creature — Elf",
        "Whenever another creature that shares a creature type with this creature enters, draw a card.", "1/1",
    ) parsesTo abilities(triggered(enters(and(another, creature, ObjectFilter.Shares(SharedQuality.CreatureType, Objects.Self))), draw(1)))

    // ---- "This way" after several instructions of the same kind

    // CR 608.2c: "each … this way" is about all of them: unread rather than read as the last one's only
    @Test
    fun eachOfWhatSeveralInstructionsDidIsNotReadAsTheLastOnes() {
        isUnread(card("Dka Sweep Twin Ruin", "{3}{B}", "Sorcery",
            "Destroy target creature. Destroy target artifact. Return each card put into a graveyard this way to the battlefield under your control."))
        isUnread(card("Dka Sweep Twin Exile", "{3}{W}", "Sorcery", "Exile target creature. Exile target artifact. For each permanent exiled this way, draw a card."))
        isUnread(card("Dka Sweep Twin Mill", "{3}{U}", "Sorcery", "Mill two cards. Target opponent mills three cards. You gain 1 life for each creature card milled this way."))
        isUnread(card("Dka Sweep Toll", "{3}{B}", "Sorcery",
            "Sacrifice a creature. Destroy all creatures. Return each creature card put into a graveyard this way to the battlefield under your control."))
    }

    // ---- What a trailing sentence belongs to

    private val castKind: (Step, Step) -> Step = { then, otherwise -> ifThen(castFromGraveyard, then, otherwise = listOf(otherwise)) }

    // CR 608.2c: "instead" replaces the instruction before it only; what follows happens either way
    @Test
    fun aSentenceAfterInsteadHappensEitherWay() {
        card("Dka Sweep Delving", "{2}{B}", "Sorcery", "Draw two cards. If this spell was cast from a graveyard, draw three cards instead. You lose 2 life.\nFlashback {5}{B}",
        ) parsesTo abilities(spell(castKind(draw(3), draw(2)), loseLife(2)), Keyword.Flashback(manaCost("{5}{B}")))
        card("Dka Sweep Silt", "{2}{U}", "Sorcery",
            "You draw two cards and target player mills two cards. If this spell was cast from a graveyard, that player mills twice that many cards instead.\nFlashback {5}{U}",
        ) parsesTo abilities(spell(draw(2), castKind(doing(Effect.Mill(Players.Target("player"), Value.Times(n(2), 2))), mill(2, Players.Target("player"))), targets = listOf(targetPlayer)),
            Keyword.Flashback(manaCost("{5}{U}")))
    }

    // CR 608.2c, 608.2h: "its controller" after the destruction is who controlled it; the last sentence isn't under the If
    @Test
    fun whatFollowsIfThatCreatureIsPutIntoAGraveyardThisWay() {
        val destroyIt = doing(Effect.Destroy(target("creature"), preBind = "destroyed", arrivedOnly = true))
        val reached = Condition.Compare(Value.Count(Objects.Bound("destroyed")), Comparison.AtLeast, n(1))
        card("Dka Sweep Grudge", "{1}{B}", "Sorcery", "Destroy target creature. If that creature is put into a graveyard this way, its controller discards a card.",
        ) parsesTo abilities(spell(destroyIt, ifThen(reached, discard(1, Players.ControllerOf(target("creature")))), targets = listOf(slot("creature", creature))))
        card("Dka Sweep Levy", "{1}{B}", "Sorcery", "Destroy target creature. If that creature is put into a graveyard this way, draw a card. You gain 2 life.",
        ) parsesTo abilities(spell(destroyIt, ifThen(reached, draw(1)), gainLife(2), targets = listOf(slot("creature", creature))))
    }

    // CR 608.2c: the creatures tapped under the If are the ones that stay tapped, under it too; life gained after it isn't
    @Test
    fun whatTheFatefulHourConditionGoverns() {
        val theirs = Objects.Each(and(creature, opponents))
        val those = Objects.Bound("tapped")
        card("Dka Sweep Hush", "{1}{W}", "Instant",
            "If you have 5 or less life, tap all creatures your opponents control. Those creatures don't untap during their controllers' next untap steps.",
        ) parsesTo abilities(spell(ifThen(fiveOrLessLife, Step.Bind(theirs, "tapped"), tapIt(those), doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap),
            Affected.Objects(those), Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(those)))))))
        card("Dka Sweep Lull", "{1}{W}", "Instant", "If you have 5 or less life, tap all attacking creatures. You gain 2 life.",
        ) parsesTo abilities(spell(ifThen(fiveOrLessLife, tapIt(Objects.Each(and(attacking, creature)))), gainLife(2)))
    }

    // CR 608.2c: "those creatures" are the ones the sentence before is about, not the group named before it
    @Test
    fun thoseCreaturesAreTheLastGroup() {
        val theirs = Objects.Each(creatureOpponentControls)
        card("Dka Sweep Turning", "{1}{W}", "Instant",
            "Creatures you control get +1/+1 until end of turn. Creatures your opponents control get -1/-1 until end of turn. If you have 5 or less life, those creatures gain defender until end of turn.",
        ) parsesTo abilities(spell(pump(Objects.Each(creatureYouControl), 1, 1), pump(theirs, -1, -1), ifThen(fiveOrLessLife, gains(theirs, Keyword.Defender))))
        card("Dka Sweep Pair", "{1}{W}", "Instant",
            "Up to two target creatures each get +1/+1 until end of turn. If you have 5 or less life, those creatures gain flying until end of turn.",
        ) parsesTo abilities(spell(pump(target("creatures"), 1, 1), ifThen(fiveOrLessLife, gains(target("creatures"), Keyword.Flying)),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))))
    }

    // ---- "That player", "them", "it"

    // CR 109.5, 608.2c: "each other player" in a trigger on your own spell is each player but you, who cast it
    @Test
    fun eachOtherPlayerIsOtherThanWhoCastTheSpell() = card("Dka Sweep Chorus", "{3}{R}", "Enchantment",
        "Whenever you cast an instant or sorcery spell, each other player may copy that spell and may choose new targets for the copy they control.",
    ) parsesTo abilities(triggered(youCast(anInstantOrSorcery), Step.ForEach(Each.Players(Players.Each(PlayerFilter.Not(PlayerFilter.Is(Players.EventPlayer)))), bind = "player",
        together = true, steps = listOf(Step.May(listOf(doing(Effect.CopySpell(attacked, Players.Bound("player"), newTargets = true))), player = Players.Bound("player"))))))

    // CR 303.4b: "attached to them" is the player whose upkeep it is
    @Test
    fun aurasAttachedToThemAreThatPlayers() = card("Dka Sweep Tallier", "{2}{R}", "Creature — Human",
        "At the beginning of each player's upkeep, this creature deals damage to that player equal to the number of Auras attached to them.", "2/2",
    ) parsesTo abilities(triggered(eachUpkeep, damage(count(and(sub("Aura"), ObjectFilter.Attached(toPlayers = Players.EventPlayer))),
        Recipients(players = Players.EventPlayer))))

    // CR 608.2c, 608.2h: "a card type with it" is the countered spell's, whatever was done between
    @Test
    fun sharingACardTypeWithItIsTheCounteredSpells() {
        val inYourHand = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))
        card("Dka Sweep Echo", "{3}{U}{U}", "Instant",
            "Counter target spell. Draw a card. You may cast a spell that shares a card type with it from your hand without paying its mana cost.",
        ) parsesTo abilities(spell(doing(Effect.Counter(target("spell"))), draw(1), doing(Effect.Cast(inYourHand, arcanum.api.PlayKind.Cast, withoutPaying = true, caster = Players.You,
            resultingSpell = ObjectFilter.Shares(SharedQuality.CardType, target("spell")), upTo = 1)), targets = listOf(slot("spell", spellFilter))))
    }

    // CR 608.2c, 701.9: both chosen cards are discarded, then you draw
    @Test
    fun bothChosenCardsAreDiscarded() {
        val hand = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))))
        card("Dka Sweep Inquest", "{2}{B}", "Sorcery", "Target opponent reveals their hand. You choose two creature cards from it. That player discards those cards. Draw a card.",
        ) parsesTo abilities(spell(doing(Effect.Reveal(hand, bind = "revealed")),
            Step.Choose(Choice.Objects(creature, n(2), n(2), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(2), ObjectFilter.Any, objects = Objects.Bound("chosen"))), draw(1), targets = listOf(targetOpponent)))
    }

    // CR 107.3, 601.2h: "removed this way" is what the cost removed
    @Test
    fun countersRemovedByTheCostAreCounted() {
        val charge = CounterKind.Named("charge")
        val all = CostPart.RemoveCounters(charge, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single), CostObjects.Self, bind = "removed")
        card("Dka Sweep Battery", "{2}", "Creature — Human",
            "{2}, Remove all charge counters from this creature: You gain X life, where X is the number of charge counters removed this way.", "1/1",
        ) parsesTo abilities(activated(cost(mana("{2}"), all), doing(Effect.GainLife(Players.You, Value.Bound("removed")))))
    }

    // CR 205.1b, 205.3: a land that "is a … artifact creature" on your turn keeps being a land
    @Test
    fun aLandThatIsAnArtifactCreatureStaysALand() = card("Dka Sweep Foundry", null, "Land", "During your turn, this land is a 2/2 Construct artifact creature with vigilance.",
    ) parsesTo abilities(static(Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Construct"))), replaceSubtypes = true),
        Mechanic.SetPowerToughness(n(2), n(2)), has(Keyword.Vigilance), condition = Condition.YourTurn))

    // CR 603.6a, 608.2c: "it" is the creature that entered, this one or another
    @Test
    fun thisOrAnotherEnteringFromAGraveyardGainsHaste() = card("Dka Sweep Rouser", "{2}{B}", "Creature — Zombie",
        "Whenever this creature or another creature enters from a graveyard, it gains haste until end of turn.", "2/2",
    ) parsesTo abilities(triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, creature)), from = Zone.Graveyard, to = Zone.Battlefield)),
        gains(entered, Keyword.Haste)))
}
