package arcanum.parser.sets.bfz

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 06: Equipment, Eldrazi and the set's other wordings no mechanic covers: "becomes blocked by one or more", a condition on a requirement,
 * a restriction on what players block with, what a defending player exiles, cards put from exile onto the battlefield.
 */
class BfzChunk06EldraziAndEquipmentTest {
    private val creatureSlot = slot("creature", creature)
    private val equipped = Objects.AttachedTo(Objects.Self)
    private val equippedCreature = ObjectFilter.Is(equipped)
    private val triggering = Objects.EventObject(EventRole.Object)
    private val seen = Objects.Bound("seen")
    private val revealed = Objects.Bound("revealed")
    private val evenManaValue = ObjectFilter.Where(Condition.Not(Condition.Odd(Value.Of(NumericProperty.ManaValue, Objects.Tested, Combine.Single))))
    private val defending = Players.DefendingPlayerOf(triggering)
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private fun eachOf(vararg filters: ObjectFilter) = Objects.Each(and(*filters))

    // CR 509.3e: once, however many colorless creatures block it; "it" is the equipped creature (CR 608.2c)
    @Test
    fun hedronBlade() = card(
        name = "Hedron Edge",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Whenever equipped creature becomes blocked by one or more colorless creatures, it gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        triggered(on(EventPattern.BecomesBlocked(equippedCreature, and(colorless, creature))), gains(triggering, Keyword.Deathtouch)),
        equip("{2}"),
    )

    // CR 118.12: the return is optional; "the creature" is the one that attacked
    @Test
    fun slabHammer() = card(
        name = "Quarry Maul",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Whenever equipped creature attacks, you may return a land you control to its owner's hand. If you do, the creature gets +2/+2 until end of turn.
            Equip {2}
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(equippedCreature)),
            Step.Pay(cost(CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(1)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(triggering, 2, 2))),
        equip("{2}"),
    )

    // CR 113.10: "this creature" is the creature that has the ability; only a creature really dealt damage is tapped
    @Test
    fun pathwayArrows() = card(
        name = "Gloomthread Arrows",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has "{2}, {T}: This creature deals 1 damage to target creature. If a colorless creature is dealt damage this way, tap it."
            Equip {2}
        """,
    ) parsesTo abilities(
        static(
            has(activated(cost(mana("{2}"), tap),
                doing(Effect.DealDamage(toObjects(target("creature")), n(1), Objects.Self, postBind = "damaged")),
                Step.ForEach(Each.Objects(Objects.Where(Objects.Bound("damaged"), and(colorless, creature))), bind = "dealt damage",
                    steps = listOf(tapIt(Objects.Bound("dealt damage")))),
                targets = listOf(creatureSlot))),
            affects = equipped,
        ),
        equip("{2}"),
    )

    // CR 608.2c-d: one choice to look, the rest part of it; CR 401.4: the rest in an order of the player's choice, one card on top has none
    @Test
    fun fertileThicket() = card(
        name = "Verdant Tangle",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you may look at the top five cards of your library. If you do, reveal up to one basic land card from among them, then put that card on top of your library and the rest on the bottom in any order.
            {T}: Add {G}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(basicLand(), n(0), n(1), from = seen), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(revealed)),
            doing(Effect.Move(Objects.Except(seen, revealed), Destination(Zone.Library, libraryPosition = -1), keptOnTop = revealed)),
        ), player = Players.You)),
        addOne("{G}"),
    )

    // CR 601.2b, 601.2h: the card revealed as the spell is cast; CR 608.2h: both powers as it resolves
    @Test
    fun titansPresence() = card(
        name = "Regent's Bearing",
        cost = "{3}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, reveal a colorless creature card from your hand.
            Exile target creature if its power is less than or equal to the revealed card's power.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Reveal(CostObjects.Choose(and(colorless, creature), count = n(1)), bind = "revealed")))),
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Power(Comparison.AtMost, power(revealed))), move(target("creature"), Zone.Exile)),
            targets = listOf(creatureSlot),
        ),
    )

    // CR 508.1d: no requirement while you control another Ally
    @Test
    fun recklessCohort() = card(
        name = "Brash Vanguard",
        cost = "{1}{R}",
        type = "Creature — Human Warrior Ally",
        pt = "2/2",
        text = "This creature attacks each combat if able unless you control another Ally.",
    ) parsesTo abilities(
        static(Mechanic.MustAttack(), condition = Condition.Not(Condition.Exists(and(another, sub("Ally"), you), atLeast = 1))),
    )

    // CR 202.3 (zero is even), 509.1b: judged as blockers are declared
    @Test
    fun voidWinnower() = card(
        name = "Null Harvester",
        cost = "{9}",
        type = "Creature — Eldrazi",
        pt = "11/9",
        text = """
            Your opponents can't cast spells with even mana values. (Zero is even.)
            Your opponents can't block with creatures with even mana values.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(and(spellFilter, evenManaValue)), players = Players.Each(PlayerFilter.Opponent)),
        static(Mechanic.CantBlock(ObjectFilter.Any), affects = eachOf(creature, evenManaValue, opponents)),
    )

    // the same restriction on attacking and blocking with creatures one other group of players controls
    @Test
    fun attackAndBlockWith() = card(
        name = "Stillwater Edict",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "Players can't attack or block with creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = eachOf(creature, power(Comparison.AtMost, 2))),
    )

    // CR 707.10d: a copy for each other creature you control the spell could target; CR 115.9c: "only": one target, however many times
    @Test
    fun zadaHedronGrinder() = card(
        name = "Kezzik, Hedron Miner",
        cost = "{3}{R}",
        type = "Legendary Creature — Goblin Ally",
        pt = "3/3",
        text = "Whenever you cast an instant or sorcery spell that targets only Kezzik, copy that spell for each other creature you control that the spell could target. Each copy targets a different one of those creatures.",
    ) parsesTo abilities(
        triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.SingleTarget(ObjectFilter.Is(Objects.Self), distinct = true))),
            doing(Effect.CopySpell(triggering, controller = Players.You, newTargets = false, forEachCouldTarget = eachOf(another, creature, you)))),
    )

    // CR 614.1c, 118.12: the counters only when both cards were put
    @Test
    fun ulamogsDespoiler() = card(
        name = "Umbral Plunderer",
        cost = "{6}",
        type = "Creature — Eldrazi Processor",
        pt = "5/5",
        text = "As this creature enters, you may put two cards your opponents own from exile into their owners' graveyards. If you do, this creature enters with four +1/+1 counters on it.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(
            mayProcess(Step.Modify(Modification.EntersWithCounters(p1p1, n(4))), count = 2).toList())))),
    )

    // CR 508.5, 608.2d: the defending player chooses as it resolves, both exiled at once
    @Test
    fun baneOfBalaGed() = card(
        name = "Scourge of Ondara",
        cost = "{7}",
        type = "Creature — Eldrazi",
        pt = "7/5",
        text = "Whenever this creature attacks, defending player exiles two permanents they control.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(defending))), n(2), n(2)), bind = "chosen", chooser = defending),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled")),
    )

    // CR 601.2i (a cast trigger), 508.5
    @Test
    fun ulamogTheCeaselessHunger() = card(
        name = "Ulzharac, the Endless Maw",
        cost = "{10}",
        type = "Legendary Creature — Eldrazi",
        pt = "10/10",
        text = """
            When you cast this spell, exile two target permanents.
            Indestructible
            Whenever Ulzharac attacks, defending player exiles the top twenty cards of their library.
        """,
    ) parsesTo abilities(
        triggered(youCastThis, move(target("permanents"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("permanents", ObjectFilter.And(listOf(permanentFilter)), min = 2, max = 2))),
        Keyword.Indestructible,
        triggered(attacksSelf, move(Objects.LibraryCards(defending, n(20), fromTop = true), Zone.Exile, postBind = "exiled")),
    )

    // CR 114.2: the emblem's owner is the target opponent, so its "you" is that player
    @Test
    fun obNixilisReignited() = card(
        name = "Orvik Unbound",
        cost = "{3}{B}{B}",
        type = "Legendary Planeswalker — Nixilis",
        loyalty = "5",
        text = """
            [+1]: You draw a card and you lose 1 life.
            [−3]: Destroy target creature.
            [−8]: Target opponent gets an emblem with "Whenever a player draws a card, you lose 2 life."
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), loseLife(1)),
        loyalty(-3, destroy(target("creature")), targets = listOf(creatureSlot)),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(triggered(on(EventPattern.Draw(PlayerFilter.Any)), loseLife(2))), Players.Target("opponent"))),
            targets = listOf(targetOpponent)),
    )

    // CR 615.1a: a shield on that creature for the turn; the source is judged as it would deal the damage (CR 609.7)
    @Test
    fun lithomancersFocus() = card(
        name = "Shapecrafter's Focus",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. Prevent all damage that would be dealt to that creature this turn by colorless sources.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(colorless, RecipientFilter(objects = ObjectFilter.Is(target("creature")))))),
                null, Duration.EndOfTurn)),
            targets = listOf(creatureSlot),
        ),
    )

    @Test
    fun blightHerder() = card(
        name = "Withering Herder",
        cost = "{5}",
        type = "Creature — Eldrazi Processor",
        pt = "4/5",
        text = "When you cast this spell, you may put two cards your opponents own from exile into their owners' graveyards. If you do, create three 1/1 colorless Eldrazi Scion creature tokens. They have \"Sacrifice this token: Add {C}.\"",
    ) parsesTo abilities(
        triggered(youCastThis, *mayProcess(create(eldraziScion, n(3)), count = 2)),
    )

    // CR 608.2d: any of that player's land cards in exile, chosen as it resolves, put at once under your control (CR 110.2a)
    @Test
    fun oblivionSower() = card(
        name = "Barren Sower",
        cost = "{6}",
        type = "Creature — Eldrazi",
        pt = "5/8",
        text = "When you cast this spell, target opponent exiles the top four cards of their library, then you may put any number of land cards that player owns from exile onto the battlefield under your control.",
    ) parsesTo abilities(
        triggered(youCastThis,
            move(Objects.LibraryCards(Players.Target("opponent"), n(4), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))), n(0), null), bind = "chosen",
                chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, controller = Players.You, postBind = "returned"),
            targets = listOf(targetOpponent)),
    )

    @Test
    fun ruinProcessor() = card(
        name = "Rubble Processor",
        cost = "{7}",
        type = "Creature — Eldrazi Processor",
        pt = "7/8",
        text = "When you cast this spell, you may put a card an opponent owns from exile into that player's graveyard. If you do, you gain 5 life.",
    ) parsesTo abilities(
        triggered(youCastThis, *mayProcess(gainLife(5))),
    )

    // CR 702.113a: a card with the keyword; CR 601.2c, 608.2d: targeted, the return optional
    @Test
    fun halimarTidecaller() = card(
        name = "Halimar Wavecaller",
        cost = "{2}{U}",
        type = "Creature — Human Wizard Ally",
        pt = "2/3",
        text = """
            When this creature enters, you may return target card with awaken from your graveyard to your hand.
            Land creatures you control have flying.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(cardFilter, kw(Keyword.Awaken.Kind))))),
        static(has(Keyword.Flying), affects = eachOf(land, creature, you)),
    )
}
