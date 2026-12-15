package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards with Equip, hexproof from, mill, protection and prowess (chunk 09). The invented names carry the oracle text of the real cards. */
class M21Chunk09EquipHexproofMillProtectionProwessTest {
    private val soul = CounterKind.Named("soul")
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val eachOpponent = Players.Each(PlayerFilter.Opponent)
    private val prowess = Keyword.Prowess

    // CR 614.1c (enters with counters), 122.1, 603.10a (a dying creature), 613.4c (+1/+1 for each counter), 702.6 (equip)
    @Test
    fun maleficScythe() = card(name = "Reaper's Soulblade", cost = "{1}{B}", type = "Artifact — Equipment", text = """
        This Equipment enters with a soul counter on it.
        Equipped creature gets +1/+1 for each soul counter on this Equipment.
        Whenever equipped creature dies, put a soul counter on this Equipment.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """) parsesTo abilities(
        entersWith(soul, n(1)),
        Value.Of(NumericProperty.Counters(soul), Objects.Self, Combine.Single).let { count ->
            static(Mechanic.ModifyPowerToughness(count, count), affects = equippedCreature)
        },
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(equippedCreature), from = Zone.Battlefield, to = Zone.Graveyard)), counters(Objects.Self, 1, soul)),
        equip("{1}"),
    )

    // CR 702.6a, 301.5 (Equipment), 613.4c
    @Test
    fun shortSword() = card(name = "Iron Shortblade", cost = "{1}", type = "Artifact — Equipment", text = """
        Equipped creature gets +1/+1.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """) parsesTo abilities(
        static(pt(1, 1), affects = equippedCreature),
        equip("{1}"),
    )

    // CR 702.11d (hexproof from a colour), 701.20 (look at, reveal, put the rest on the bottom in a random order)
    @Test
    fun garruksHarbinger() = card(name = "Thornback Forerunner", cost = "{1}{G}{G}", type = "Creature — Beast", pt = "4/3", text = """
        Hexproof from black
        Whenever this creature deals combat damage to a player or planeswalker, look at that many cards from the top of your library. You may reveal a creature card or Garruk planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """) parsesTo abilities(
        Keyword.HexproofFrom(ObjectFilter.OfColor(Color.Black)),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = planeswalker, players = PlayerFilter.Any), combat = true)),
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, Value.EventAmount, fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, and(sub("Garruk"), planeswalker)), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 702.11d (hexproof from a colour), 702.17 (reach), 603.2 (dealt damage), 111.1 (token)
    @Test
    fun sporewebWeaver() = card(name = "Mossweb Spinner", cost = "{2}{G}", type = "Creature — Spider", pt = "1/4", text = """
        Reach, hexproof from blue
        Whenever this creature is dealt damage, you gain 1 life and create a 1/1 green Saproling creature token.
        """) parsesTo abilities(
        Keyword.Reach,
        Keyword.HexproofFrom(ObjectFilter.OfColor(Color.Blue)),
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient)),
            gainLife(1), create(creatureToken("Saproling", listOf(Color.Green), 1, 1, name = "Saproling Token"))),
    )

    // CR 701.17 (mill), 613.4c, 604.3 (a characteristic-defining number), 404 (graveyard)
    @Test
    fun carrionGrub() = card(name = "Gravepit Grub", cost = "{3}{B}", type = "Creature — Insect", pt = "0/5", text = """
        This creature gets +X/+0, where X is the greatest power among creature cards in your graveyard.
        When this creature enters, mill four cards. (Put the top four cards of your library into your graveyard.)
        """) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(Value.Of(NumericProperty.Power, Objects.Each(inYourGraveyard(creature)), Combine.Greatest), n(0))),
        triggered(entersSelf, mill(4)),
    )

    // CR 701.17, 121.2 (each card drawn is its own event)
    @Test
    fun teferisTutelage() = card(name = "Mind-Drain Tutelage", cost = "{2}{U}", type = "Enchantment", text = """
        When this enchantment enters, draw a card, then discard a card.
        Whenever you draw a card, target opponent mills two cards. (They put the top two cards of their library into their graveyard.)
        """) parsesTo abilities(
        triggered(entersSelf, draw(1), discard(1)),
        triggered(on(EventPattern.Draw(PlayerFilter.You)), mill(2, Players.Target("opponent")), targets = listOf(TargetSlot("opponent", TargetKind.Players(PlayerFilter.Opponent),
            min = Value.Fixed(1), max = Value.Fixed(1)))),
    )

    // CR 701.17, 603.2, 205.3 (a Rogue), 404 (graveyard), 702.19 (deathtouch)
    @Test
    fun thievesGuildEnforcer() = card(name = "Cutpurse Initiate", cost = "{B}", type = "Creature — Human Rogue", pt = "1/1", text = """
        Flash
        Whenever this creature or another Rogue you control enters, each opponent mills two cards.
        As long as an opponent has eight or more cards in their graveyard, this creature gets +2/+1 and has deathtouch.
        """) parsesTo abilities(
        Keyword.Flash,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Rogue"), you))), mill(2, eachOpponent)),
        static(pt(2, 1), has(Keyword.Deathtouch), condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
            and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 8)))), atLeast = 1)),
    )

    // CR 702.16 (protection from a quality, one per listed quality), 702.9 (flying), 702.7, 702.15
    @Test
    fun baneslayerAngel() = card(name = "Gilded Archangel", cost = "{3}{W}{W}", type = "Creature — Angel", pt = "5/5", text = """
        Flying, first strike, lifelink, protection from Demons and from Dragons
        """) parsesTo abilities(
        Keyword.Flying, Keyword.FirstStrike, Keyword.Lifelink,
        Keyword.Protection(sub("Demon")), Keyword.Protection(sub("Dragon")),
    )

    // CR 702.16 (protection from multicolored), 702.20 (vigilance), 122.1, 603.10a ("had a +1/+1 counter": last known information)
    @Test
    fun basrisLieutenant() = card(name = "Shieldbearer Captain", cost = "{3}{W}", type = "Creature — Human Knight", pt = "3/4", text = """
        Vigilance, protection from multicolored
        When this creature enters, put a +1/+1 counter on target creature you control.
        Whenever this creature or another creature you control dies, if it had a +1/+1 counter on it, create a 2/2 white Knight creature token with vigilance.
        """) parsesTo abilities(
        Keyword.Vigilance, Keyword.Protection(ObjectFilter.Multicolored),
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, creatureYouControl)), from = Zone.Battlefield, to = Zone.Graveyard)),
            create(creatureToken("Knight", listOf(Color.White), 2, 2, abilities = listOf(Keyword.Vigilance), name = "Knight Token")),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.HasCounter(p1p1, 1))),
    )

    // CR 702.16 (protection from planeswalkers), 601.2b (additional cost), 702.12 (indestructible)
    @Test
    fun sparkhunterMasticore() = card(name = "Warded Masticore", cost = "{3}", type = "Artifact Creature — Masticore", pt = "3/4", text = """
        As an additional cost to cast this spell, discard a card.
        Protection from planeswalkers
        {1}: This creature deals 1 damage to target planeswalker.
        {3}: This creature gains indestructible until end of turn.
        """) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        Keyword.Protection(planeswalker),
        activated(cost(mana("{1}")), damage(1, toObjects(target("planeswalker"))), targets = listOf(slot("planeswalker", planeswalker))),
        activated(cost(mana("{3}")), untilEndOfTurn(Objects.Self, has(Keyword.Indestructible))),
    )

    // CR 702.108a (prowess), 603.2
    @Test
    fun jeskaiElder() = card(name = "Gale Chanter", cost = "{1}{U}", type = "Creature — Human Monk", pt = "1/2", text = """
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        Whenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.
        """) parsesTo abilities(
        prowess,
        triggered(combatDamageToAPlayer,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
    )

    // CR 702.108a, 702.9
    @Test
    fun mistralSinger() = card(name = "Tidecaller Siren", cost = "{2}{U}", type = "Creature — Siren", pt = "2/2", text = """
        Flying
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        """) parsesTo abilities(Keyword.Flying, prowess)

    // CR 702.108a, 603.2, 404.1 (instant or sorcery card in the graveyard)
    @Test
    fun shipwreckDowser() = card(name = "Tidebinder Sage", cost = "{3}{U}{U}", type = "Creature — Merfolk Wizard", pt = "3/3", text = """
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        When this creature enters, return target instant or sorcery card from your graveyard to your hand.
        """) parsesTo abilities(
        prowess,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 601.2f (cost reduction), 702.108a, 701.22 (scry)
    @Test
    fun stormwingEntity() = card(name = "Surgewing Elemental", cost = "{3}{U}{U}", type = "Creature — Elemental", pt = "3/3", text = """
        This spell costs {2}{U} less to cast if you've cast an instant or sorcery spell this turn.
        Flying
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        When this creature enters, scry 2.
        """) parsesTo abilities(
        Ability.Static(listOf(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}{U}")!!, times = n(1)))),
            affects = Affected.Objects(Objects.Self),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(or(instant, sorcery), PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
        Keyword.Flying,
        prowess,
        triggered(entersSelf, scry(2)),
    )

    // CR 702.108a, 602.2 (sacrifice cost), 120.3 (damage equal to its power; last known information 608.2h)
    @Test
    fun heartfireImmolator() = card(name = "Emberbolt Adept", cost = "{1}{R}", type = "Creature — Human Wizard", pt = "2/2", text = """
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        {R}, Sacrifice this creature: It deals damage equal to its power to target creature or planeswalker.
        """) parsesTo abilities(
        prowess,
        activated(cost(mana("{R}"), sacrificeSelf), damage(power(Objects.Self), toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )
}
