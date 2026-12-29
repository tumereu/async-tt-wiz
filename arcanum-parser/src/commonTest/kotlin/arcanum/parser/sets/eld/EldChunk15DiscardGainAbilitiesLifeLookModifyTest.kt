package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 15: lord and conditional-ability statics, an any-number-of-modes combat damage trigger, look-at-top-and-reveal triggers, life drains, a Knight Adventure. */
class EldChunk15DiscardGainAbilitiesLifeLookModifyTest {
    private val everyPlayer = Players.Each(PlayerFilter.Any)
    private val colorsAmongYourPermanents = Value.CountDistinct(Objects.Each(and(permanentFilter, you)), SharedQuality.Color)

    // CR 700.2 (choose any number of modes), 510.2, 701.9 (discard), 119.3, 121.1, 701.21a/101.4 (each player sacrifices)
    @Test
    fun skerrick() = card(name = "Skerrick, Jester of Mischief", cost = "{2}{B}{B}", type = "Legendary Creature — Faerie Rogue", pt = "3/3", text = """
            Flying, haste
            Whenever Skerrick deals combat damage to a player, choose any number —
            • Each player discards a card.
            • Each player loses 1 life and draws a card.
            • Each player sacrifices a creature of their choice.
        """) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        Ability.Triggered(combatDamageToAPlayer, Instructions(modes = modes(
            mode(doing(Effect.Discard(everyPlayer, n(1), ObjectFilter.Any))),
            mode(doing(Effect.LoseLife(everyPlayer, n(1))), doing(Effect.Draw(everyPlayer, n(1)))),
            mode(Step.ForEach(Each.Players(everyPlayer), "player", listOf(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)), bind = "sacrificed",
                    chooser = Players.Bound("player")),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
            min = 0, max = 3))),
    )

    // CR 611.3a (a static ability that depends on a condition), 702.9
    @Test
    fun glidefox() = card(name = "Glidefox", cost = "{1}{W}", type = "Creature — Fox", pt = "2/2", text = """
            As long as you control an artifact or enchantment, this creature has flying.
        """) parsesTo abilities(static(has(Keyword.Flying), condition = Condition.Exists(and(or(artifact, enchantment), you), 1)))

    // CR 613.1f, 702.111 (menace), 111.1, 701.12/108.4 (gain control: CR 701.12), 118.12
    @Test
    fun fiferOfTheVermin() = card(name = "Fifer of the Vermin", cost = "{1}{B}", type = "Creature — Human Warlock", pt = "1/3", text = """
            Rats you control have menace.
            {1}{B}, {T}: Create a 1/1 black Rat creature token.
            {2}{B}{B}, {T}, Sacrifice three Rats: Gain control of target creature.
        """) parsesTo abilities(
        static(has(Keyword.Menace), affects = Objects.Each(and(sub("Rat"), you))),
        activated(cost(mana("{1}{B}"), tap), create(creatureToken("Rat", listOf(Color.Black), 1, 1))),
        activated(cost(mana("{2}{B}{B}"), tap, CostPart.Sacrifice(CostObjects.Choose(sub("Rat"), count = n(3)))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.11 (hexproof), 602.2, 701.26a (tapping needs an untapped permanent)
    @Test
    fun gleamingWyrm() = card(name = "Gleaming Wyrm", cost = "{4}{U}{U}", type = "Creature — Dragon", pt = "5/6", text = """
            Flying
            As long as you control four or more artifacts, this creature has hexproof. (It can't be the target of spells or abilities your opponents control.)
            Tap two untapped artifacts you control: Draw a card.
        """) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Hexproof), condition = Condition.Exists(and(artifact, you), 4)),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(artifact, count = n(2)))), draw(1)),
    )

    // CR 603.4 (intervening if), 701.20 (look at, reveal), 401.4
    @Test
    fun triumphantChallenger() = card(name = "Triumphant Challenger", cost = "{2}{W}", type = "Creature — Human Knight", pt = "3/3", text = """
            When this creature enters, if you control another Knight, look at the top five cards of your library. You may reveal a Knight, Aura, Equipment, or legendary artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """) parsesTo abilities(
        triggered(entersSelf,
        Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(or(sub("Knight"), sub("Aura"), sub("Equipment"), and(legendary, artifact)), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))),
        move(Objects.Bound("chosen"), Zone.Hand),
        Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        interveningIf = Condition.Exists(and(another, sub("Knight"), you), 1)),
    )

    // CR 701.20, 401.4 (random order on the bottom)
    @Test
    fun aerieOwlet() = card(name = "Aerie Owlet", cost = "{W/U}{W/U}{W/U}{W/U}", type = "Artifact Creature — Bird", pt = "3/3", text = """
            Flying
            When this creature enters, look at the top four cards of your library. You may reveal an artifact or enchantment card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
        Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(or(artifact, enchantment), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))),
        move(Objects.Bound("chosen"), Zone.Hand),
        Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 603.2, 119.3, 118.8
    @Test
    fun vesha() = card(name = "Vesha, First of Duskwood", cost = "{B}{B}{B}", type = "Legendary Creature — Elf Noble", pt = "2/3", text = """
            Whenever Vesha or another black creature you control enters, each opponent loses 1 life and you gain 1 life.
            {T}, Sacrifice another black creature: Draw a card.
        """) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(or(isSelf, and(another, ObjectFilter.OfColor(Color.Black), creature, you)), to = Zone.Battlefield)),
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1))), gainLife(1)),
        activated(cost(tap, sacrificeA(and(another, ObjectFilter.OfColor(Color.Black), creature))), draw(1)),
    )

    // CR 603.2, 602.2, 400.7, 118.8
    @Test
    fun hearthKitten() = card(name = "Hearth Kitten", cost = "{B}", type = "Creature — Cat", pt = "1/1", text = """
            When this creature enters, each opponent loses 1 life and you gain 1 life.
            Sacrifice a Food: Return this card from your graveyard to the battlefield.
        """) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1))), gainLife(1)),
        activated(cost(sacrificeA(aFood)), move(Objects.Self, Zone.Battlefield, postBind = "returned")),
    )

    // CR 508.1, 603.2, 118.8, 400.7
    @Test
    fun chargersOath() = card(name = "Chargers' Oath", cost = "{1}{W}{B}", type = "Enchantment", text = """
            Whenever a Knight you control attacks, each opponent loses 1 life and you gain 1 life.
            {6}{W}{B}, Sacrifice this enchantment: Return all Knight creature cards from your graveyard to the battlefield.
        """) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(sub("Knight"), you))), Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1))), gainLife(1)),
        activated(cost(mana("{6}{W}{B}"), sacrificeSelf),
            move(Objects.Each(and(sub("Knight"), creature, inYourGraveyard())), Zone.Battlefield)),
    )

    // CR 508.1b, 506.3, 119.3
    @Test
    fun vengeanceOfCrows() = card(name = "Vengeance of Crows", cost = "{3}{B}", type = "Enchantment", text = """
            Whenever a creature attacks you or a planeswalker you control, that creature's controller loses 1 life and you gain 1 life.
        """) parsesTo abilities(
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))),
            Step.Do(Effect.LoseLife(Players.ControllerOf(Objects.EventObject(EventRole.Object)), n(1))), gainLife(1)),
    )

    // CR 613.4c, 702.9, 603.2, 111.1
    @Test
    fun selea() = card(name = "Selea, Weaver of Wonders", cost = "{1}{W}{U}{B}", type = "Legendary Creature — Faerie Warlock", pt = "2/3", text = """
            Flying, deathtouch, lifelink
            Other creatures you control with flying get +1/+0.
            Whenever you cast an artifact or enchantment spell, create a 1/1 blue Faerie creature token with flying.
        """) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        Keyword.Lifelink,
        static(pt(1, 0), affects = Objects.Each(and(another, creature, you, kw(Keyword.Flying)))),
        triggered(youCast(or(artifact, enchantment)), create(creatureToken("Faerie", listOf(Color.Blue), 1, 1, listOf(Keyword.Flying)))),
    )

    // CR 613.4c, 105.2, 106.1, 605.1a
    @Test
    fun burrowElder() = card(name = "Prism Elder", cost = "{1}{G}{W}", type = "Creature — Treefolk Druid", pt = "0/0", text = """
            Vigilance
            This creature gets +1/+1 for each color among permanents you control.
            {T}: For each color among permanents you control, add one mana of that color.
        """) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.ModifyPowerToughness(colorsAmongYourPermanents, colorsAmongYourPermanents)),
        activated(cost(tap), add(ManaKind.EachColorAmong(Objects.Each(and(permanentFilter, you))))),
    )

    // CR 613.4c, 506.4, 508.1
    @Test
    fun furyOfThePlains() = card(name = "Fury of the Plains", cost = "{2}{R}", type = "Enchantment", text = """
            Attacking non-Human creatures you control get +1/+0 and have trample.
        """) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Trample), affects = Objects.Each(and(attacking, not(sub("Human")), creature, you))),
    )

    // CR 613.4c, 205.3
    @Test
    fun rallyingVeteran() = card(name = "Rallying Veteran", cost = "{R}{W}", type = "Creature — Human Knight", pt = "2/2", text = """
            Other Knights you control get +1/+1.
        """) parsesTo abilities(static(pt(1, 1), affects = Objects.Each(and(another, sub("Knight"), you))))

    // CR 613.4c, 205.3h
    @Test
    fun rowanSGuard() = card(name = "Rowan's Guard", cost = "{3}{R}", type = "Creature — Human Knight", pt = "3/3", text = """
            First strike
            As long as you control a Rowan planeswalker, this creature gets +3/+0.
        """) parsesTo abilities(
        Keyword.FirstStrike,
        static(pt(3, 0), condition = Condition.Exists(and(sub("Rowan"), ObjectFilter.Type(CardType.Planeswalker), you), 1)),
    )

    // CR 613.4c, 100.2a, 201.2
    @Test
    fun sixGnomes() = card(name = "Six Gnomes", cost = "{1}{R}", type = "Creature — Dwarf", pt = "2/2", text = """
            This creature gets +1/+1 for each other creature named Six Gnomes you control.
            A deck can have up to seven cards named Six Gnomes.
        """) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(another, creature, ObjectFilter.Named("Six Gnomes"), you)), count(and(another, creature, ObjectFilter.Named("Six Gnomes"), you)))),
        static(Mechanic.UpToInDeck(7)),
    )

    // CR 613.4c, 611.3a
    @Test
    fun glimmerwing() = card(name = "Glimmerwing", cost = "{1}{W}{U}", type = "Creature — Faerie", pt = "1/1", text = """
            Flying, vigilance
            This creature gets +1/+1 as long as you control an artifact.
            This creature gets +1/+1 as long as you control an enchantment.
        """) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        static(pt(1, 1), condition = Condition.Exists(and(artifact, you), 1)),
        static(pt(1, 1), condition = Condition.Exists(and(enchantment, you), 1)),
    )

    // CR 716.2 (Adventure), 702.15 (lifelink), 119.3, 119.4, 107.3 (X from a count)
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun smittenFencer() = cardFaces(Layout.Adventure,
        card(name = "Smitten Fencer", cost = "{1}{B}", type = "Creature — Human Knight", pt = "2/1", text = "Lifelink",
        ) to abilities(Keyword.Lifelink),
        card(name = "Courting Gift", cost = "{B}", type = "Sorcery — Adventure",
            text = "You gain X life and each opponent loses X life, where X is the number of Knights you control. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(
            Step.Bind(Objects.Each(and(sub("Knight"), you)), "counted"),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Bound("counted")))),
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Count(Objects.Bound("counted")))))),
    )
}
