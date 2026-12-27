package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 04: rally (an ability word, CR 207.2c): one trigger for this creature or another Ally you control entering (CR 603.2).
 */
class BfzChunk04RallyTest {
    private val yourCreatures = Objects.Each(creatureYouControl)
    private val seen = Objects.Bound("seen")
    private val revealed = Objects.Bound("revealed")

    private fun rally(vararg steps: Step, targets: List<TargetSlot> = emptyList()): Ability =
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Ally"), you))), *steps, targets = targets, abilityWord = "Rally")

    // CR 608.2c-d: one choice to look, everything after it part of it; CR 701.20a: the Allies kept are revealed; CR 401.4: both orders are the player's
    @Test
    fun mundaAmbushLeader() = card(
        name = "Oresk, Hedron Vanguard",
        cost = "{2}{R}{W}",
        type = "Legendary Creature — Kor Ally",
        pt = "3/4",
        text = """
            Haste
            Rally — Whenever Oresk or another Ally you control enters, you may look at the top four cards of your library. If you do, reveal any number of Ally cards from among them, then put those cards on top of your library in any order and the rest on the bottom in any order.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        rally(Step.May(listOf(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(sub("Ally"), n(0), null, from = seen), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(revealed)),
            doing(Effect.Move(Objects.Except(seen, revealed), Destination(Zone.Library, libraryPosition = -1), keptOnTop = revealed)),
            doing(Effect.Reorder(revealed, chooser = Players.You)),
        ), player = Players.You)),
    )

    // CR 118.12: an optional payment as the ability resolves
    @Test
    fun grovetenderDruids() = card(
        name = "Verdant Tender Druids",
        cost = "{2}{G}{W}",
        type = "Creature — Elf Druid Ally",
        pt = "3/3",
        text = "Rally — Whenever this creature or another Ally you control enters, you may pay {1}. If you do, create a 1/1 green Plant creature token.",
    ) parsesTo abilities(
        rally(
            Step.Pay(cost(mana("{1}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Plant", listOf(Color.Green), 1, 1))),
        ),
    )

    // CR 102.3: each opponent
    @Test
    fun kalastriaHealer() = card(
        name = "Duskblood Healer",
        cost = "{1}{B}",
        type = "Creature — Vampire Cleric Ally",
        pt = "1/2",
        text = "Rally — Whenever this creature or another Ally you control enters, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(rally(loseLife(1, Players.Each(arcanum.api.PlayerFilter.Opponent)), gainLife(1)))

    // CR 603.3d: the target is chosen as the trigger goes on the Stack
    @Test
    fun korEntanglers() = card(
        name = "Kor Snarebinders",
        cost = "{4}{W}",
        type = "Creature — Kor Soldier Ally",
        pt = "3/4",
        text = "Rally — Whenever this creature or another Ally you control enters, tap target creature an opponent controls.",
    ) parsesTo abilities(rally(tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))))

    // ---- "creatures you control gain …": CR 611.2c, the creatures there as it resolves

    @Test
    fun chasmGuide() = card(
        name = "Cragpath Guide",
        cost = "{3}{R}",
        type = "Creature — Goblin Scout Ally",
        pt = "3/2",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain haste until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Haste)))

    @Test
    fun firemantleMage() = card(
        name = "Cinderveil Mage",
        cost = "{2}{R}",
        type = "Creature — Human Shaman Ally",
        pt = "2/2",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain menace until end of turn. (A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Menace)))

    @Test
    fun heroOfGomaFada() = card(
        name = "Hero of Skyreach Pass",
        cost = "{4}{W}",
        type = "Creature — Human Knight Ally",
        pt = "4/3",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain indestructible until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Indestructible)))

    @Test
    fun korBladewhirl() = card(
        name = "Kor Hookspinner",
        cost = "{1}{W}",
        type = "Creature — Kor Soldier Ally",
        pt = "2/2",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain first strike until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.FirstStrike)))

    @Test
    fun lanternScout() = card(
        name = "Beacon Scout",
        cost = "{2}{W}",
        type = "Creature — Human Scout Ally",
        pt = "3/2",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain lifelink until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Lifelink)))

    @Test
    fun makindiPatrol() = card(
        name = "Cliffside Patrol",
        cost = "{2}{W}",
        type = "Creature — Human Knight Ally",
        pt = "2/3",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain vigilance until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Vigilance)))

    @Test
    fun onduChampion() = card(
        name = "Skyreach Champion",
        cost = "{2}{R}{R}",
        type = "Creature — Minotaur Warrior Ally",
        pt = "4/3",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain trample until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.Trample)))

    @Test
    fun resoluteBlademaster() = card(
        name = "Undaunted Bladeleader",
        cost = "{3}{R}{W}",
        type = "Creature — Human Soldier Ally",
        pt = "2/2",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control gain double strike until end of turn.",
    ) parsesTo abilities(rally(gains(yourCreatures, Keyword.DoubleStrike)))

    @Test
    fun tajuruBeastmaster() = card(
        name = "Thornclaw Beastmaster",
        cost = "{5}{G}",
        type = "Creature — Elf Warrior Ally",
        pt = "5/5",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(rally(pump(yourCreatures, 1, 1)))

    @Test
    fun tajuruWarcaller() = card(
        name = "Thornclaw Warcaller",
        cost = "{3}{G}{G}",
        type = "Creature — Elf Warrior Ally",
        pt = "2/1",
        text = "Rally — Whenever this creature or another Ally you control enters, creatures you control get +2/+2 until end of turn.",
    ) parsesTo abilities(rally(pump(yourCreatures, 2, 2)))
}
