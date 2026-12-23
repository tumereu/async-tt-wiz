package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 07b: the Interventions (modal X spells with "twice X"), a number chosen at random, protection from mana values, a toughness equal
 * to devotion, and a planeswalker casting opponents' exiled cards. The invented names carry the oracle text of the real cards. */
class ThbChunk07bInterventionsTest {
    private val x = Value.Announced("X")
    private val twiceX = Value.Times(x, 2)

    // CR 700.2 (modes), 107.3a (X announced), 613.4c (-X/-X), 115.1 (up to twice X targets, CR 601.2c)
    @Test
    fun umbralIntercession() = card(
        name = "Umbral Intercession",
        cost = "{X}{B}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature gets -X/-X until end of turn. You gain X life.
            • Exile up to twice X target cards from graveyards.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(x, -1), Value.Times(x, -1))),
                doing(Effect.GainLife(Players.You, x)),
                targets = listOf(slot("creature", creature))),
            // the slot is named after the cards it targets (xln chunk 04: "cards from graveyards")
            mode(move(target("cards"), Zone.Exile, postBind = "exiled"),
                targets = listOf(TargetSlot("cards", TargetKind.Objects(and(cardFilter, inZone(Zone.Graveyard))), min = n(0), max = twiceX))),
        ))),
    )

    // CR 700.2, 107.3a; CR 601.2c: exactly X targets (an X too large for the legal targets can't be chosen); 119.3 (twice X life)
    @Test
    fun dawnwardIntercession() = card(
        name = "Dawnward Intercession",
        cost = "{X}{W}{W}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy X target artifacts and/or enchantments.
            • Target player gains twice X life.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(destroy(target("permanent")),
                targets = listOf(TargetSlot("permanent", TargetKind.Objects(or(artifact, enchantment)), min = x, max = x))),
            mode(doing(Effect.GainLife(Players.Target("player"), twiceX)), targets = listOf(targetPlayer)),
        ))),
    )

    // CR 700.2, 107.3a; 701.23 (search for up to X cards, revealed), 701.24 (shuffle); 120.3 (twice X damage to each creature with flying)
    @Test
    fun wildgroveIntercession() = card(
        name = "Wildgrove Intercession",
        cost = "{X}{G}{G}",
        type = "Sorcery",
        text = """
            Choose one —
            • Search your library for up to X land cards, reveal them, put them into your hand, then shuffle.
            • Wildgrove Intercession deals twice X damage to each creature with flying.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(doing(Effect.Search(Players.You, land, max = x, reveal = true, zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
                move(Objects.Bound("found"), Zone.Hand), shuffle),
            mode(damage(twiceX, toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind)))))),
        ))),
    )

    // CR 700.2, 107.3a; 701.20 (look at the top X), 401.4 (the rest on the bottom in a random order); 118.12 (counter unless its controller
    // pays twice {X}: twice the X announced, a generic cost)
    @Test
    fun tidewiseIntercession() = card(
        name = "Tidewise Intercession",
        cost = "{X}{U}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Look at the top X cards of your library. Put up to two of them into your hand and the rest on the bottom of your library in a random order.
            • Counter target spell unless its controller pays twice {X}.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(doing(Effect.LookAt(Objects.LibraryCards(Players.You, x, fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(0), n(2), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
            mode(Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = twiceX))), payer = Players.ControllerOf(target("spell")), mandatory = false, bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Counter(target("spell")))),
                targets = listOf(slot("spell", spellFilter))),
        ))),
    )

    // CR 508.1d (attacks each combat if able); 614.12, 607.2d (a number chosen at random as it enters, remembered); 702.16a (protection from
    // each mana value other than that number: every object has a mana value, CR 202.3)
    @Test
    fun tarkosTheUnbroken() = card(
        name = "Tarkos the Unbroken",
        cost = "{R}{R}{W}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "6/1",
        text = """
            Tarkos attacks each combat if able.
            As Tarkos enters, choose 2, 3, or 4 at random.
            Tarkos has protection from each mana value other than the chosen number.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Number(n(2), n(4)), bind = "number", chooser = Players.You, remember = true, atRandom = true)))))),
        static(has(Keyword.Protection(not(ObjectFilter.ManaValue(Comparison.Equal, Value.Remembered("number")))))),
    )

    // CR 604.3, 208.2a (a characteristic-defining toughness), 700.5 (devotion to white); 603.6a, 603.10a (another creature enters or dies)
    @Test
    fun pelionSunwardDemigod() = card(
        name = "Pelion, Sunward Demigod",
        cost = "{W}{W}",
        type = "Legendary Enchantment Creature — Demigod",
        pt = "2/*",
        text = """
            Pelion's toughness is equal to your devotion to white. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)
            Whenever another creature you control enters or dies, you gain 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(null, Value.Devotion(listOf(Color.White), players = Players.You)), characteristicDefining = true),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(another, creature, you), to = Zone.Battlefield),
            EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard))), gainLife(1)),
    )

    // CR 606 (loyalty abilities), 111.10 (a token with a quoted ability), 508.1/509.1 (attacks or blocks), 406.3 (exiled face up);
    // CR 608.2c ("that player": the returned permanent's owner, who chooses the card); 608.2g, 601.2 (cast as it resolves, in any order),
    // 118.9 (without paying), 305.9 (a land can't be cast), 406.3 (face-down cards aren't among them)
    @Test
    fun lyssaDreamwovenMuse() = card(
        name = "Lyssa, Dreamwoven Muse",
        cost = "{3}{U}{B}",
        type = "Legendary Planeswalker — Lyssa",
        loyalty = "5",
        text = """
            [+1]: Create a 2/3 blue and black Nightmare creature token with "Whenever this token attacks or blocks, each opponent exiles the top two cards of their library."
            [−3]: Return target nonland permanent to its owner's hand, then that player exiles a card from their hand.
            [−7]: You may cast up to three spells from among face-up cards your opponents own from exile without paying their mana costs.
        """,
    ) parsesTo abilities(
        loyalty(1, create(creatureToken("Nightmare", listOf(Color.Blue, Color.Black), 2, 3, abilities = listOf(
            triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))),
                move(Objects.LibraryCards(Players.Each(PlayerFilter.Opponent), n(2), fromTop = true), Zone.Exile, postBind = "exiled")),
        )))),
        loyalty(-3, move(target("permanent"), Zone.Hand),
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.OwnerOf(target("permanent"))))), n(1), n(1)),
                bind = "chosen", chooser = Players.OwnerOf(target("permanent"))),
            move(Objects.Bound("chosen"), Zone.Exile),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        loyalty(-7, doing(Effect.Cast(Objects.Each(and(inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Opponent), not(ObjectFilter.HasStatus(Status.FaceDown)))),
            PlayKind.Cast, withoutPaying = true, caster = Players.You, resultingSpell = not(land), upTo = 3))),
    )
}
