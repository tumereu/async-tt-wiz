package arcanum.parser.sets.aer

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 09: scry, a mana ability needing an artifact, blocking rules, artifact tokens and copies, damage and destroying. */
class AerChunk09CombatTokensDamageDestroyTest {
    private val artifactCreatureTypes = listOf(CardType.Artifact, CardType.Creature)
    private val thopter = creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying), types = artifactCreatureTypes)
    private val servo = creatureToken("Servo", emptyList(), 1, 1, types = artifactCreatureTypes)
    private val gremlin = creatureToken("Gremlin", listOf(Color.Red), 2, 2)
    private val x = Value.Announced("X")
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1))
    private val toPlayerOrPlaneswalker = Recipients(target = "player or planeswalker")

    // ---- Scry

    // CR 613.4c, 701.22a
    @Test
    fun bleakConclusion() = card(
        name = "Bleak Conclusion",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target creature gets -2/-2 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), -2, -2), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 503.1, 701.22a, 601.2i (cast), 118.12 (an optional payment as it resolves)
    @Test
    fun beastwrightsCodex() = card(
        name = "Beastwright's Codex",
        cost = "{3}",
        type = "Artifact",
        text = """
            At the beginning of your upkeep, scry 1.
            Whenever you cast a creature spell, you may pay {G}. If you do, draw a card.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, scry(1)),
        triggered(youCast(creature), Step.Pay(manaCost("{G}"), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), draw(1))),
    )

    // ---- Mana

    // CR 605.1a, 602.5b (the activation condition), 119.4 (paying life)
    @Test
    fun pinnacleOfInvention() = card(
        name = "Pinnacle of Invention",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add one mana of any color. Activate only if you control an artifact.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap, CostPart.PayLife(n(1))), add(ManaKind.Choose(n(1))), rules = anyTime.copy(condition = youControl(artifact, atLeast = 1))),
    )

    // ---- Blocking

    // CR 509.1a
    @Test
    fun bazaarWatchbot() = card(
        name = "Bazaar Watchbot",
        cost = "{3}",
        type = "Artifact Creature — Construct",
        pt = "3/1",
        text = "This creature can block an additional creature each combat.",
    ) parsesTo abilities(
        static(Mechanic.CanBlockAdditional(1)),
    )

    // CR 509.1b
    @Test
    fun brazenVaultcreeper() = card(
        name = "Brazen Vaultcreeper",
        cost = "{1}{W}",
        type = "Creature — Dwarf Rogue",
        pt = "3/1",
        text = "This creature can't be blocked by artifact creatures.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(artifact, creature))),
    )

    // CR 509.1b
    @Test
    fun backcountryTusker() = card(
        name = "Backcountry Tusker",
        cost = "{2}{R}{G}",
        type = "Creature — Boar",
        pt = "4/4",
        text = "This creature can't be blocked by creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 509.1b: only artifact creatures are out of its reach
    @Test
    fun marshwindDrake() = card(
        name = "Marshwind Drake",
        cost = "{2}{U}",
        type = "Creature — Drake",
        pt = "2/3",
        text = """
            Flying
            This creature can't block artifact creatures.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(attackers = and(artifact, creature))),
    )

    // ---- Tokens

    // CR 707.2 (any artifact, whoever controls it), 611.2a (haste has no duration), 603.7 (the next end step, whoever's turn)
    @Test
    fun gearframeDuplicator() = card(
        name = "Gearframe Duplicator",
        cost = "{3}",
        type = "Artifact Creature — Assembly-Worker",
        pt = "2/3",
        text = "{7}: Create a token that's a copy of target artifact. That token gains haste. Exile it at the beginning of the next end step.",
    ) parsesTo abilities(
        activated(manaCost("{7}"),
            create(TokenSpec.CopyOf(target("artifact")), bind = "tokens"),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("tokens")), Duration.Indefinitely)),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(move(Objects.Bound("tokens"), Zone.Exile))))),
            targets = listOf(slot("artifact", artifact))),
    )

    // CR 700.4, 111.4
    @Test
    fun wireworkScuttler() = card(
        name = "Wirework Scuttler",
        cost = "{4}",
        type = "Artifact Creature — Insect",
        pt = "2/2",
        text = "When this creature dies, create a 1/1 colorless Thopter artifact creature token with flying.",
    ) parsesTo abilities(
        triggered(diesSelf, create(thopter)),
    )

    // CR 603.6a, 603.6c: one ability with two events
    @Test
    fun helperbotBlueprint() = card(
        name = "Helperbot Blueprint",
        cost = "{2}",
        type = "Artifact",
        text = "When this artifact enters or is put into a graveyard from the battlefield, create a 1/1 colorless Servo artifact creature token.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
        )), create(servo)),
    )

    // CR 608.2g (cast during the resolution), 601.3e (the mana value of the spell it would be), 118.9
    @Test
    fun captainBorinsExpertise() = card(
        name = "Captain Borin's Expertise",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = """
            Create three 1/1 colorless Servo artifact creature tokens.
            You may cast a spell with mana value 3 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        spell(
            create(servo, n(3)),
            doing(Effect.Cast(
                Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
                PlayKind.Cast,
                withoutPaying = true,
                caster = Players.You,
                resultingSpell = and(nonland, manaValue(Comparison.AtMost, 3)),
                upTo = 1,
            )),
        ),
    )

    // ---- Damage

    // CR 602.1, 701.21a, 120.3
    @Test
    fun slagsideGearbreaker() = card(
        name = "Slagside Gearbreaker",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "2/3",
        text = "{T}, Sacrifice an artifact: This creature deals 2 damage to each opponent.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeA(artifact)), damage(2, eachOpponent)),
    )

    // CR 115.1, 120.3. The damage is one event (CR 608.2f): AerChunk09CombatTokensDamageDestroyScenariosTest.cindersGainLifeOnce plays that; the
    // two steps here are how the model writes different amounts today and follow the model if that fix changes it.
    @Test
    fun ravenousCinders() = card(
        name = "Ravenous Cinders",
        cost = "{2}{R}",
        type = "Instant",
        text = "Ravenous Cinders deals 3 damage to target creature and 2 damage to target player or planeswalker.",
    ) parsesTo abilities(
        spell(damage(3, toObjects(target("creature"))), damage(2, toPlayerOrPlaneswalker),
            targets = listOf(slot("creature", creature), playerOrPlaneswalker)),
    )

    // CR 113.7a ("it" is the sacrificed artifact, as it last existed), 700.4
    @Test
    fun contraptionOfCinders() = card(
        name = "Contraption of Cinders",
        cost = "{1}",
        type = "Artifact",
        text = """
            {R}, Sacrifice this artifact: It deals 1 damage to target player or planeswalker.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{R}"), sacrificeSelf), damage(1, toPlayerOrPlaneswalker), targets = listOf(playerOrPlaneswalker)),
        triggered(diesSelf, draw(1)),
    )

    // ---- Destroying

    // CR 701.8a, 301.7 (a Vehicle needn't be a creature)
    @Test
    fun boldTeardown() = card(
        name = "Bold Teardown",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature or Vehicle.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(creature, vehicle)))),
    )

    // CR 700.2, 701.8a, 509.1b, 611.2c
    @Test
    fun recklessMeddling() = card(
        name = "Reckless Meddling",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Choose one —
            • Destroy target artifact.
            • Creatures without flying can't block this turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying)))), Mechanic.CantBlock(attackers = ObjectFilter.Any))),
        ),
    )

    // CR 107.3a (X announced once), 115.1, 701.8a
    @Test
    fun unleashThePests() = card(
        name = "Unleash the Pests",
        cost = "{X}{X}{R}",
        type = "Sorcery",
        text = "Destroy X target artifacts. Create X 2/2 red Gremlin creature tokens.",
    ) parsesTo abilities(
        spell(destroy(target("artifacts")), create(gremlin, x),
            targets = listOf(TargetSlot("artifacts", TargetKind.Objects(artifact), min = x, max = x)),
            announced = listOf("X")),
    )

    // CR 701.8a, 701.23a, 701.24a (no shuffle unless the library was searched), 201.2
    @Test
    fun korvathsTreachery() = card(
        name = "Korvath's Treachery",
        cost = "{3}{U}{B}",
        type = "Sorcery",
        text = "Destroy target creature. You may search your library and/or graveyard for a card named Korvath, Master of Brass, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Korvath, Master of Brass"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle),
            ), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )
}
