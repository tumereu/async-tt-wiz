package arcanum.parser.sets.kld

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Kaladesh chunk 13 (and 14's Diabolic Tutor): looks and searches, life loss, power and toughness changes, +1/+1 counters, a sacrifice by
 * every player, tapping and untapping, and an additional trigger.
 */
class KldChunk13SearchCountersSacrificeTest {
    private val youControlAnArtifact: Condition = Condition.Exists(and(artifact, you), atLeast = 1)
    private val servo = creatureToken("Servo", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature))
    private fun mayPayOne(vararg then: Step): Array<Step> = arrayOf(
        Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
        ifThen(Condition.Did("paid"), *then),
    )

    // ---- Look and search

    // CR 401.4: you order the cards put on the bottom
    @Test
    fun brasswingCrane() = card(
        name = "Brasswing Crane",
        cost = "{1}{U}",
        type = "Creature — Bird",
        pt = "1/3",
        text = """
            Flying
            When this creature enters, look at the top four cards of your library. You may reveal an artifact card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(artifact, min = n(0), max = n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1)))),
    )

    // CR 701.23b, 107.14
    @Test
    fun harmonizeWithAether() = card(
        name = "Harmonize with Aether",
        cost = "{G}",
        type = "Sorcery",
        text = "Search your library for a basic land card, reveal it, put it into your hand, then shuffle. You get {E}{E} (two energy counters).",
    ) parsesTo abilities(
        spell(search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle, getEnergy(2)),
    )

    // CR 205.3m, 608.2d
    @Test
    fun assemblyDrone() = card(
        name = "Assembly Drone",
        cost = "{5}",
        type = "Artifact Creature — Assembly-Worker",
        pt = "4/4",
        text = "When this creature enters, you may search your library for an Assembly-Worker creature card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(
            listOf(search(and(sub("Assembly-Worker"), creature), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
            player = Players.You)),
    )

    // CR 701.23d: a card of no stated quality must be found; Effect.Search.min left out says exactly that ("a card")
    @Test
    fun grimTutelage() = card(
        name = "Grim Tutelage",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Search your library for a card, put that card into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(cardFilter), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // ---- Life

    // CR 603.2: "that player" is the opponent who cast the spell
    @Test
    fun velmarTariffConsul() = card(
        name = "Velmar, Tariff Consul",
        cost = "{1}{W}{B}",
        type = "Legendary Creature — Human Advisor",
        pt = "2/3",
        text = "Whenever an opponent casts a noncreature spell, that player loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(noncreatureSpell, PlayerFilter.Opponent)), loseLife(2, Players.EventPlayer), gainLife(2)),
    )

    // CR 701.26a
    @Test
    fun bazaarWatcher() = card(
        name = "Bazaar Watcher",
        cost = "{B}",
        type = "Creature — Human Rogue",
        pt = "1/1",
        text = "Whenever this creature becomes tapped, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(isSelf)), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 118.12, 602.5b
    @Test
    fun backroomSchemes() = card(
        name = "Backroom Schemes",
        cost = "{1}{B}",
        type = "Enchantment",
        text = """
            Whenever an artifact you control enters, you may pay {1}. If you do, each opponent loses 1 life and you gain 1 life.
            {1}{B}, Sacrifice this enchantment: Destroy target creature. Activate only if you control two or more artifacts.
        """,
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)), *mayPayOne(loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1))),
        activated(cost(mana("{1}{B}"), sacrificeSelf), destroy(target("creature")), targets = listOf(slot("creature", creature)),
            rules = anyTime.copy(condition = Condition.Exists(and(artifact, you), atLeast = 2))),
    )

    // ---- Power and toughness

    // CR 613.4c
    @Test
    fun foremanOfTheForge() = card(
        name = "Foreman of the Forge",
        cost = "{3}",
        type = "Artifact Creature — Construct",
        pt = "2/3",
        text = "Other artifact creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, artifact, creature, you))),
    )

    // CR 611.3a
    @Test
    fun smogalleyOperative() = card(
        name = "Smogalley Operative",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = "As long as you control an artifact, this creature gets +1/+0 and has deathtouch.",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Deathtouch), condition = youControlAnArtifact),
    )

    @Test
    fun smokestackBat() = card(
        name = "Smokestack Bat",
        cost = "{2}{B}",
        type = "Creature — Bat",
        pt = "2/1",
        text = """
            Flying
            This creature gets +1/+0 as long as you control an artifact.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 0), condition = youControlAnArtifact),
    )

    // CR 205.3j: a Nissa planeswalker is one with the planeswalker type Nissa
    @Test
    fun keeperOfTheAetherRoot() = card(
        name = "Keeper of the Aether Root",
        cost = "{3}{G}",
        type = "Creature — Elemental",
        pt = "2/4",
        text = """
            Reach (This creature can block creatures with flying.)
            As long as you control a Nissa planeswalker, this creature gets +2/+0 and has vigilance. (Attacking doesn't cause it to tap.)
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(pt(2, 0), has(Keyword.Vigilance), condition = Condition.Exists(and(sub("Nissa"), planeswalker, you), atLeast = 1)),
    )

    @Test
    fun gearwrightsHelper() = card(
        name = "Gearwright's Helper",
        cost = "{R}",
        type = "Creature — Human Artificer",
        pt = "1/2",
        text = "This creature gets +1/+1 as long as you control an artifact.",
    ) parsesTo abilities(
        static(pt(1, 1), condition = youControlAnArtifact),
    )

    // CR 205.3m: every permanent of either type, once
    @Test
    fun trinketForeman() = card(
        name = "Trinket Foreman",
        cost = "{2}{W}",
        type = "Creature — Dwarf Artificer",
        pt = "3/2",
        text = """
            Servos and Thopters you control get +1/+1.
            {3}{W}: Create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(sub("Servo"), sub("Thopter")), you))),
        activated(manaCost("{3}{W}"), create(servo)),
    )

    @Test
    fun rebelEmberhand() = card(
        name = "Rebel Emberhand",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = "As long as you control a Chandra planeswalker, this creature gets +1/+0 and has first strike. (It deals combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.FirstStrike), condition = Condition.Exists(and(sub("Chandra"), planeswalker, you), atLeast = 1)),
    )

    // ---- +1/+1 counters

    // CR 603.2, 118.12: "that creature" is the one that entered
    @Test
    fun sturdyHandiwork() = card(
        name = "Sturdy Handiwork",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            Whenever a creature you control enters, you may pay {1}. If you do, put a +1/+1 counter on that creature.
            {5}{G}, Sacrifice this enchantment: Put a +1/+1 counter on each creature you control.
        """,
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), *mayPayOne(counters(Objects.EventObject(EventRole.After)))),
        activated(cost(mana("{5}{G}"), sacrificeSelf), counters(Objects.Each(creatureYouControl))),
    )

    // CR 603.2c: PlayerCountersPut is one event for all the counters an effect gives
    @Test
    fun aetherMouldingRig() = card(
        name = "Aether Moulding Rig",
        cost = "{3}",
        type = "Artifact",
        text = """
            Whenever you get one or more {E} (energy counters), put a +1/+1 counter on target creature you control.
            {4}, {T}: You get {E}.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.PlayerCountersPut(PlayerFilter.You, CounterKind.Energy)), counters(target("creature")),
            targets = listOf(slot("creature", creatureYouControl))),
        activated(cost(mana("{4}"), tap), getEnergy(1)),
    )

    // CR 701.14a, 608.2c
    @Test
    fun cullTheFrail() = card(
        name = "Cull the Frail",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature you control. Then that creature fights target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(counters(target("creature")), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl),
                slot("second creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 603.6c
    @Test
    fun tenthSpanPatrol() = card(
        name = "Tenth Span Patrol",
        cost = "{1}{W}",
        type = "Creature — Dwarf Soldier",
        pt = "1/1",
        text = "Whenever another creature you control leaves the battlefield, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield)), counters(Objects.Self)),
    )

    // CR 602.1a, 702.12
    @Test
    fun guildSmuggler() = card(
        name = "Guild Smuggler",
        cost = "{1}{B}",
        type = "Creature — Aetherborn Rogue",
        pt = "3/1",
        text = "{1}, Sacrifice an artifact: Put a +1/+1 counter on this creature. It gains indestructible until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(artifact)), counters(Objects.Self), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 115.6 (any number: none is allowed), 601.2d (each target chosen gets at least one: the engine asks for the division)
    @Test
    fun brambleGearhulk() = card(
        name = "Bramble Gearhulk",
        cost = "{3}{G}{G}",
        type = "Artifact Creature — Construct",
        pt = "4/4",
        text = """
            Trample
            When this creature enters, distribute four +1/+1 counters among any number of target creatures you control.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, counters(target("creatures"), Value.DividedShare),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = null).copy(divided = n(4)))),
    )

    // ---- Sacrifice

    // CR 101.4, 608.2d: every player, you included; one permanent of two types may be the choice for both
    @Test
    fun sunderingGearhulk() {
        val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))
        val kinds = listOf("artifact" to artifact, "creature" to creature, "enchantment" to enchantment, "planeswalker" to planeswalker)
        card(
            name = "Sundering Gearhulk",
            cost = "{3}{W}{W}",
            type = "Artifact Creature — Construct",
            pt = "4/5",
            text = """
                Vigilance
                When this creature enters, each player chooses an artifact, a creature, an enchantment, and a planeswalker from among the nonland permanents they control, then sacrifices the rest.
            """,
        ) parsesTo abilities(
            Keyword.Vigilance,
            triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true,
                steps = kinds.map { (word, type) ->
                    Step.Choose(Choice.Objects(and(type, nonland, permanentFilter, theirs), n(1), n(1)), bind = "kept $word", chooser = Players.Bound("player"),
                        text = "Choose ${if (word.first() in "aeiou") "an" else "a"} $word from among the nonland permanents you control.")
                } + doing(Effect.Sacrifice(Objects.Except(Objects.Each(and(nonland, permanentFilter, theirs)),
                    Objects.Union(kinds.map { (word, _) -> Objects.Bound("kept $word") })))))),
        )
    }

    // ---- Tap and untap

    // CR 701.26a, 121.1
    @Test
    fun preciseJab() = card(
        name = "Precise Jab",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Tap target creature.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 701.26b
    @Test
    fun theatricalRewind() = card(
        name = "Theatrical Rewind",
        cost = "{1}{U}",
        type = "Instant",
        text = "Untap all nonland permanents you control.",
    ) parsesTo abilities(
        spell(untapIt(Objects.Each(and(nonland, permanentFilter, you)))),
    )

    @Test
    fun festiveBravery() = card(
        name = "Festive Bravery",
        cost = "{G}",
        type = "Instant",
        text = "Untap target creature. It gets +1/+3 until end of turn.",
    ) parsesTo abilities(
        spell(untapIt(target("creature")), pump(target("creature"), 1, 3), targets = listOf(slot("creature", creature))),
    )

    // CR 205.1b ("It's still a land"), 611.2a (until your next turn), 114.2 (the emblem)
    @Test
    fun nerissaLivingForce() = card(
        name = "Nerissa, Living Force",
        cost = "{3}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "5",
        text = """
            [+1]: Untap target land you control. Until your next turn, it becomes a 5/5 Elemental creature with haste. It's still a land.
            [−3]: Return target permanent card from your graveyard to your hand.
            [−6]: You get an emblem with "Whenever a land you control enters, you may draw a card."
        """,
    ) parsesTo abilities(
        loyalty(1, untapIt(target("land")), doing(Effect.ApplyMechanics(listOf(
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
            Mechanic.SetPowerToughness(n(5), n(5)),
            has(Keyword.Haste)), Affected.Objects(target("land")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("land", and(land, you)))),
        loyalty(-3, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(permanentCard)))),
        loyalty(-6, doing(Effect.CreateEmblem(listOf(triggered(landfall, Step.May(listOf(draw(1)), player = Players.You))), Players.You))),
    )

    // ---- Triggers an additional time

    // CR 603.2d
    @Test
    fun omniharmonicon() = card(
        name = "Omniharmonicon",
        cost = "{4}",
        type = "Artifact",
        text = "If an artifact or creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.",
    ) parsesTo abilities(
        static(Mechanic.TriggersAdditionalTime(EventPattern.ZoneChange(or(artifact, creature), to = Zone.Battlefield), and(permanentFilter, you))),
    )
}
