package arcanum.engine.decision

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Subtype
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** [Decision.ChooseObjects.named]: the word its names go after. */
private val THEY_WORD = Regex("""\b[Tt]hey\b""")

/**
 * Names one decision; an [arcanum.engine.input.Input.Answer] quotes it. Serialised as the plain string. It depends only
 * on what is asked, of whom, and how many inputs the game has had before it on its line
 * ([arcanum.engine.state.GameState.inputCount]): state-based actions, triggers, timestamps and a host's reorder of a
 * library never change it, so the same question asked again after an undo is the same decision on every host, and
 * any input in between makes it another.
 */
@Serializable(with = DecisionIdSerializer::class)
data class DecisionId(val value: String) {
    override fun toString(): String = value
}

/**
 * Something a player has to decide before the engine can go on (D58): data only, never a callback, so it can wait
 * for days, cross devices or be answered by another player (P7, D11). [player] is who decides by the rules; [source]
 * the object the decision is about, when there is one. Each kind is answered with the [Answer] of the same name.
 */
@Serializable
sealed interface Decision {
    val id: DecisionId
    val player: PlayerId
    val source: ObjectId?

    /**
     * The decision's kind in words ("Divide", "Targets"), the same on every platform, for keys a host keeps or sends.
     * Written out, not the class's runtime name: a shrunk Android build may name a nested class "Decision$Divide" where
     * the JVM says "Divide".
     */
    val kind: String get() = when (this) {
        is Targets -> "Targets"
        is Modes -> "Modes"
        is Announce -> "Announce"
        is ManaPayment -> "ManaPayment"
        is May -> "May"
        is ChooseObjects -> "ChooseObjects"
        is ChooseOption -> "ChooseOption"
        is ChooseColor -> "ChooseColor"
        is ChooseColors -> "ChooseColors"
        is ChooseSubtype -> "ChooseSubtype"
        is ChooseCardType -> "ChooseCardType"
        is ChooseCardName -> "ChooseCardName"
        is ChooseNumber -> "ChooseNumber"
        is ChoosePlayer -> "ChoosePlayer"
        is Divide -> "Divide"
        is OrderTriggers -> "OrderTriggers"
        is ChooseReplacement -> "ChooseReplacement"
        is LegendRule -> "LegendRule"
        is Random -> "Random"
        is NamedCard -> "NamedCard"
        is Manual -> "Manual"
    }

    /** Choose targets for slot [slot] among [options] (CR 601.2c, 603.3d): [min] to [max] (null: any number). */
    @Serializable @SerialName("targets")
    data class Targets(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val slot: String, val options: List<TargetRef>, val min: Int, val max: Int?,
        // cr 45
        /** What each target gets of an amount divided already, in the order they are chosen, when other targets are chosen for a spell or ability on the Stack
         * (the division stays, CR 115.7f, 707.10c) and it matters which gets which; else empty. A host says so. */
        val amounts: List<Int> = emptyList(),
    ) : Decision {
        companion object {
            /**
             * The [slot] of the choice of which target "change a target of target spell or ability to this creature" changes (CR
             * 115.7b), asked when it could change several: [source] is the spell or ability whose target changes, [options] its targets
             * that may change, and the new target the source of the ability resolving.
             */
            const val CHANGED_TARGET = "to change"

            // cr 45
            /** The [ChooseOption.text] of the choice that follows when the target chosen there was chosen for several instances of the word "target": which of those
             * targets changes (CR 115.3, 115.7b). The options are the sentences of the text they are in. */
            const val WHICH_PLACE = "Which of its targets changes?"
        }
    }

    /** Choose modes (CR 700.2, 601.2b): [min] to [max] of [options], by index; the same one again if [repeatable]. */
    @Serializable @SerialName("modes")
    data class Modes(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val options: List<ModeOption>, val min: Int, val max: Int, val repeatable: Boolean = false,
        /** blb: the chosen modes' pawprints add up to at most this (CR 700.2i). */
        val pawprintLimit: Int? = null,
        /** cr 14: entwine (CR 702.42a): [min] to this many, or else all of them ([max]), no number between; null: any from [min] to [max]. */
        val fewerThanAll: Int? = null,
    ) : Decision {
        /** Whether [count] modes may be chosen. */
        fun allows(count: Int): Boolean = count in min..max && (fewerThanAll == null || count <= fewerThanAll || count == max)
    }

    /** Announce the value of [name] ("X", CR 107.3a, 601.2b): at least [min], at most [max] when known. */
    @Serializable @SerialName("announce")
    data class Announce(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val name: String, val min: Int, val max: Int? = null,
    ) : Decision

    /** Pay [cost] (CR 601.2g–h, 605.3): which mana in the pool, which mana abilities, which other ways ([options]);
     * [suggestion] is the engine's suggested payment (§7.8), empty when it found none. */
    @Serializable @SerialName("mana-payment")
    data class ManaPayment(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val cost: ManaCost, val options: List<ManaUse>, val suggestion: List<ManaUse>,
        /** mh3 fixes: a cost paid while something resolves contains {X}, so mana spent "only on costs that contain {X}" may pay it
         * (CR 106.6, 107.3); a cast or activation reads it from its total cost. */
        val xCost: Boolean = false,
        /** The choices of objects the costs of [options]' mana abilities ask (collecting evidence, discarding, exiling a card from a
         * graveyard): the payer chooses them (CR 601.2h, 605.3a, 701.59a). An option lists one working set; a [ManaUse.Ability] of
         * the same ability with any other set these allow pays too. */
        val costChoices: List<ManaCostChoice> = emptyList(),
        /** How [suggestion] keeps the payer's other spells and abilities payable, when it differs from the plain order or the
         * candidates were too many to compare ([KeptOpen]); null otherwise. For a host's logs: it changes nothing. */
        val keptOpen: KeptOpen? = null,
        // cr 45
        /** What may be paid instead of [cost], the payer's choice: the costs other announcements of its hybrid and Phyrexian symbols, made before the
         * cost was reduced, leave (CR 601.2b, 601.2f, 118.7e, 118.13a: {W/U}{W/B} less {W} is {W/B}, or {U}). A payment that pays one of them
         * pays; the [ManaUse.Life.symbol] of [options], [suggestion] and an answer is a place in [cost] all the same. */
        val orCosts: List<ManaCost> = emptyList(),
    ) : Decision

    /** Yes or no: "you may …" (CR 608.2d), or pay [cost] on resolution (CR 118.12, D40) when given. Not [payable]: the
     * cost can't be paid and only "no" is accepted; asked rather than skipped because the player's "Skip when I have no
     * choice" is off and the skip would depend on cards only they may see (I-D18). [about]: the objects the question is about
     * when [source] is the ability's object rather than they ("You may reveal the first card you draw each turn as you draw it"
     * asks of the card being drawn, CR 701.20a), for a host to show with it; empty when [source] is what it asks about. */
    @Serializable @SerialName("may")
    data class May(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val text: String, val cost: Cost? = null, val payable: Boolean = true,
        val about: List<ObjectId> = emptyList(),
    ) : Decision

    /** Choose [min] to [max] (null: any number) of [options], not targeting (CR 608.2d, 701.x): a card to discard, a
     * creature to sacrifice, cards from among them. [text] says what for. [total], when given: the chosen must also add up
     * to at least that, its [arcanum.api.Total.atLeast] a fixed value (collecting evidence, CR 701.59a; crew, CR 702.122a); an
     * answer below it is refused, and [arcanum.engine.CastScreen.selection] says when it is reached. */
    @Serializable @SerialName("objects")
    data class ChooseObjects(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val options: List<ObjectId>, val min: Int, val max: Int?, val text: String,
        val total: arcanum.api.Total? = null,
        /** For a choice made paying a cost while casting or activating (CR 601.2f–h): the printed cost part it chooses for,
         * so a host can show its phrase ([arcanum.api.Cost.spans]); null for other choices or a cost not printed. */
        val cost: CostPartAt? = null,
        /** For a choice "from among" a group of cards (those just revealed, looked at or exiled: "Reveal the top four cards of
         * your library. You may put a creature card from among them into your hand."): the group's cards it can't choose,
         * shown to the chooser with [options] (a host draws them beside the options, not to be chosen); for [revealsCompanion], the player's
         * companions whose condition their deck fails. Empty otherwise. */
        val others: List<ObjectId> = emptyList(),
        /** A choice "from among" a group of cards (as [others] says): [options] and [others] together are the whole group. When
         * exactly one combination of them is legal the engine chooses it without asking (CR 609.3) and records
         * [arcanum.engine.change.GameEvent.ChosenWithoutAsking] instead. */
        val among: Boolean = false,
        /** The players [text]'s "they" means when they aren't the chooser ([arcanum.api.Step.Choose.they]: "Choose a creature from among
         * the nonland permanents they control." asked of you for each player in turn); [named] puts a host's names for them in brackets
         * after it. Empty when its words name no other player. */
        val they: List<PlayerId> = emptyList(),
    ) : Decision {
        /** Whether the answer puts all of [options] in an order, the first chosen first (CR 401.4, 404.3, 608.2g): as many answers as there are orders,
         * though every one of them names the same objects. */
        val orders: Boolean get() = options.size > 1 && min == options.size && max == options.size && text.startsWith(ORDER)

        /** Whether it asks which companion to reveal as the game starts, or none (CR 103.2b), [revealCompanion]'s words. */
        val revealsCompanion: Boolean get() = source == null && text.startsWith(REVEAL_COMPANION) && text.endsWith(AS_COMPANION)

        /** [text] with [name]'s name for each of [they] in brackets after its first "they" ("… they (Bob) control."), the card's words
         * kept; as [text] when [they] is empty or it has no "they". */
        fun named(name: (PlayerId) -> String): String {
            if (they.isEmpty()) return text
            val word = THEY_WORD.find(text) ?: return text
            return text.substring(0, word.range.last + 1) + " (" + they.joinToString { name(it) } + ")" + text.substring(word.range.last + 1)
        }

        companion object {
            private const val REVEAL_COMPANION = "Reveal "
            private const val AS_COMPANION = " as your companion?"

            /** The [text] of revealing one of the companions [names], or none, as the game starts (CR 103.2b). */
            fun revealCompanion(names: List<String>): String = REVEAL_COMPANION + (names.distinct().singleOrNull() ?: "one of these") + AS_COMPANION

            /** What the [text] of every choice of an order ([orders]) begins with. */
            const val ORDER = "Order"

            /** The [text] of arranging cards put into their owner's graveyard at the same time (CR 404.3): the first chosen lies on top. */
            const val ORDER_INTO_GRAVEYARD = "Order into your graveyard, first on top"

            /** The [text] of arranging the cards a search found as they go on top of their owner's library (CR 401.4): the first chosen lies on top. */
            const val ORDER_FOUND_ONTO_LIBRARY = "Order on top of your library, first on top"

            /** The [text] of choosing the order in which the effects of several cards spliced onto a spell happen (CR 702.47b). */
            const val ORDER_SPLICED = "Order the spliced cards: the effect of the first one chosen happens first"
        }
    }

    /** Choose one of named [options] ("odd or even"). [text], when given, says what the choice is about where neither a
     * source nor the options do: the engine's own questions, such as the loop choice ([LoopStop]), or how to pay a cost
     * with two ways (forage, CR 701.61a). [naming]: the object an
     * option names (a mulligan action's card, CR 103.5b), so answers naming a card hidden from a player aren't listed to them
     * (P7) and a host shows such an option only to the players who may see that card. */
    @Serializable @SerialName("option")
    data class ChooseOption(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val options: List<String>,
        val text: String? = null,
        val naming: Map<String, ObjectId> = emptyMap(),
        /** For choosing one of two separated piles (options "first" and "second", CR 701.20 Fact or Fiction style): the piles'
         * cards, so a host can show them; null for other choices. */
        val piles: Piles? = null,
        /** aer fixes: for a choice between ways to pay a cost (CR 601.2b, 602.2b) that is asked even when only one of them can be paid now, since
         * that one takes something its payer may want to keep (a loyalty counter): those of [options] that can't be paid now (CR 118.3). They are
         * refused; a host shows them as such, and may answer with the one left for a player who doesn't want to be asked. Empty for other choices. */
        val unpayable: List<String> = emptyList(),
    ) : Decision

    /** The two piles of a pile choice ([ChooseOption.piles]): [first] answers "first", [second] "second". [secondFaceDown]: the
     * second pile is face down ("a face-down pile and a face-up pile"): its cards stay hidden from the chooser and every player
     * but the one who separated them, so a host shows only how many it holds; the first pile is then face up and shown to all. */
    @Serializable
    data class Piles(val first: List<ObjectId>, val second: List<ObjectId>, val secondFaceDown: Boolean = false)

    /** Choose a colour among [among], answered with [Answer.ColorChoice]; [colorless]: colourless is offered too, answered with
     * [Answer.Colorless] ("one mana of any type that a land you control could produce", "… that land produced": a type
     * includes colorless, CR 106.1b, 106.7); never for a choice of a colour (CR 105.4). */
    @Serializable @SerialName("color")
    data class ChooseColor(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val among: List<Color>,
        val colorless: Boolean = false,
    ) : Decision

    /**
     * Choose [min] to [max] different colours among [among] at once, answered with [Answer.Colors]: "two mana of different colors"
     * (CR 106.1a, [max] = [min], the number of mana), "choose two colors", "the color or colors of your choice" (CR 105.1, 105.3: one
     * to five). Asked only when there is a choice: with no more colours offered than must be chosen, all of them are taken.
     */
    @Serializable @SerialName("colors")
    data class ChooseColors(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val among: List<Color>, val min: Int, val max: Int,
    ) : Decision

    /** Choose a subtype: a creature type when [among] is null (CR 205.3e), else one of [among] (basic land types). */
    @Serializable @SerialName("subtype")
    data class ChooseSubtype(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val among: List<Subtype>? = null,
    ) : Decision

    /** Choose a card type among [among]. */
    @Serializable @SerialName("card-type")
    data class ChooseCardType(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val among: List<CardType>,
    ) : Decision

    /** Name a card matching [filter] (CR 201.3). */
    @Serializable @SerialName("card-name")
    data class ChooseCardName(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val filter: ObjectFilter,
    ) : Decision

    /** Choose a number from [min] to [max] (null: no upper limit). */
    @Serializable @SerialName("number")
    data class ChooseNumber(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val min: Int, val max: Int?,
    ) : Decision

    /** Choose a player among [options]. */
    @Serializable @SerialName("player")
    data class ChoosePlayer(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val options: List<PlayerId>,
    ) : Decision

    /** Divide [amount] among [among], at least [minEach] each (CR 601.2d); also assigning an attacker's combat damage
     * among its blockers (CR 510.1c–d), where [lethal] says what each needs from this creature, beyond what the player's others assign or still can
     * (CR 510.1e), before the next can get damage beyond it
     * and the defending player or planeswalker may be among [among] for trample; [suggested] is a legal division to
     * offer first (combat: lethal damage to each in turn, the rest to the defender with trample, else to the first). [most]: the most each may
     * get (none listed: any amount); [prompt]: what is divided, when it isn't what the source's text says it divides: a prevention shield's
     * [amount] among the sources of simultaneous damage, no more than each deals (CR 615.7). [unblocked]: how combat damage may also be assigned, whatever
     * the blockers get, "as though it weren't blocked"; null: it may not. */
    @Serializable @SerialName("divide")
    data class Divide(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val amount: Int, val among: List<TargetRef>, val minEach: Int, val lethal: List<Share> = emptyList(),
        val suggested: List<Share> = emptyList(), val most: List<Share> = emptyList(), val prompt: String? = null,
        val unblocked: AsUnblocked? = null,
    ) : Decision {
        /** The most [target] may get. */
        fun most(target: TargetRef): Int = most.firstOrNull { it.target == target }?.amount ?: amount
    }

    // cr 58
    /** An attacker's combat damage assigned "as though it weren't blocked" (CR 510.1b, c): all of it to those of [least], in their order, each with the
     * least it gets before the next can get any (the attacked planeswalker's loyalty before its controller, with trample over planeswalkers, CR 702.19c).
     * [only]: nothing gets past the blockers any other way (it has no trample, or no more than lethal damage for them). */
    @Serializable
    data class AsUnblocked(val least: List<Share>, val only: Boolean) {
        /** Whether [given], the shares of all the damage, are such an assignment. */
        fun allows(given: List<Share>): Boolean {
            val got = least.map { l -> given.filter { it.target == l.target }.sumOf { it.amount } }
            return given.all { g -> g.amount == 0 || least.any { it.target == g.target } } &&
                least.indices.all { i -> got.drop(i + 1).sum() == 0 || got[i] >= least[i].amount }
        }
    }

    /** Order triggered abilities that triggered at once (CR 603.3b): the first in [Answer.Order] goes on the Stack first. */
    @Serializable @SerialName("order-triggers")
    data class OrderTriggers(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId? = null,
        val triggers: List<TriggerOption>,
    ) : Decision

    /** Choose which replacement effect applies first (CR 616.1, D36; one at a time, the rest are checked again). */
    @Serializable @SerialName("replacement")
    data class ChooseReplacement(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val options: List<ReplacementOption>,
    ) : Decision

    /** The legend rule (CR 704.5j): keep one of [among], which share the name [name]; the rest go to the graveyard. */
    @Serializable @SerialName("legend-rule")
    data class LegendRule(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId? = null,
        val name: String, val among: List<ObjectId>,
    ) : Decision

    /** A random result the host answers at once with its own randomness (D25). */
    @Serializable @SerialName("random")
    data class Random(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val what: RandomKind,
    ) : Decision

    /**
     * The card named [name], which needn't be in the game ("create a copy of the card with the chosen name", CR 707.12):
     * the engine has no cards of its own, so the host answers [Answer.NamedCard] with that card's definition at once, as it
     * answers a [Random] result.
     */
    @Serializable @SerialName("named-card")
    data class NamedCard(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val name: String,
    ) : Decision

    /** Something to do by hand (D61): [text] is shown; answered [Answer.Done]. The engine no longer asks it: what it can't carry out
     * is named by [arcanum.engine.CardSupport.manualParts] and not done. Its removal waits for the owner (stored engine states may name it). */
    @Serializable @SerialName("manual")
    data class Manual(
        override val id: DecisionId, override val player: PlayerId, override val source: ObjectId?,
        val text: String,
    ) : Decision
}

/**
 * Where a cost part a choice pays for is printed: part [part] (an index in [arcanum.api.Cost.parts]) of the cost of the ability
 * being activated when [ability] is null, else of the cost stated by the spell's ability [ability] (an additional cost, an
 * alternative cost, CR 601.2b, f; a keyword's ability stands for its keyword's cost).
 */
@Serializable
data class CostPartAt(val ability: arcanum.engine.view.AbilityOrigin?, val part: Int)

/** One mode of a modal spell or ability (CR 700.2), with its printed [text] when known. */
@Serializable
data class ModeOption(val index: Int, val text: String?, val available: Boolean = true, val pawprints: Int = 0)

/** [amount] for [target], in a division. */
@Serializable
data class Share(val target: TargetRef, val amount: Int)

/** One triggered ability waiting to go on the Stack: [index] into the waiting list, its [source], its printed [text] (a
 * keyword's name for a keyword's trigger) and which of its source's abilities it is ([origin], D23). [event]: what it triggered on, when
 * the same ability is among the options more than once (CR 603.3b: "return that card" for each of two creatures that died). */
@Serializable
data class TriggerOption(
    val index: Int, val source: ObjectId?, val text: String?, val origin: arcanum.engine.view.AbilityOrigin? = null,
    val event: arcanum.engine.state.TriggerEvent? = null,
)

/** One replacement effect that could apply ([index] for the answer), from [source], with its [text]. */
@Serializable
data class ReplacementOption(val index: Int, val source: ObjectId?, val text: String?)

/** What kind of random result a [Decision.Random] needs (D25). */
@Serializable
sealed interface RandomKind {
    @Serializable @SerialName("coin") data object CoinFlip : RandomKind
    /** [count] rolls of a [sides]-sided die (CR 706). */
    @Serializable @SerialName("die") data class Die(val sides: Int, val count: Int) : RandomKind
    /**
     * [count] of [among] at random, in random order, answered [Answer.RandomObjects] with distinct objects of [among]; a
     * shuffle asks for all of a library's cards this way (D25).
     *
     * [library]: for a shuffle, the whole library of the deciding player as it is when shuffled, top first ([among] and
     * the cards the shuffle leaves out, CR 701.24b); empty for other random picks. It may differ from the library of
     * the state the decision is asked in, because a step's changes are made once its decisions are answered: cards found
     * by a search earlier in the same step have left it ("search …, put them onto the battlefield, then shuffle").
     */
    @Serializable @SerialName("objects") data class Objects(val among: List<ObjectId>, val count: Int,
        val library: List<ObjectId> = emptyList()) : RandomKind
}

/**
 * The objects the cost of mana ability [ability] of [source] chooses (CR 601.2h, 605.3a): at least [min] and at most [max] of
 * [options] (with [total], those whose property reaches it: collecting evidence, CR 701.59a), said as [text]; the choice is the
 * [index]th [Answer.Objects] of a [ManaUse.Ability] of it.
 */
/**
 * What a suggested payment ([Decision.ManaPayment.suggestion]) keeps open: of the payer's [wanted] spells and abilities (the cards
 * in their hand, those they may use from other zones, their permanents' activated abilities, whatever their timing), how many
 * the sources left after it can still pay the mana of ([keeps]), and after the plain order's payment [plain] ([plainKeeps]);
 * [opened]: the objects whose spell or ability only the suggestion leaves payable. [tooMany]: the payments to compare were too
 * many, so the suggestion is the plain order's.
 */
@Serializable
data class KeptOpen(
    val wanted: Int, val keeps: Int, val plainKeeps: Int, val plain: List<ManaUse>,
    val opened: List<ObjectId> = emptyList(), val tooMany: Boolean = false,
)

@Serializable
data class ManaCostChoice(
    val source: ObjectId, val ability: arcanum.engine.view.AbilityOrigin, val index: Int, val options: List<ObjectId>,
    val min: Int, val max: Int?, val total: arcanum.api.Total? = null, val text: String = "",
)

/**
 * One way to pay part of a mana cost (CR 601.2g–h): mana already in the pool, a mana ability to activate (with the
 * colour it should make when it makes a choice), objects used another way (convoke, delve, improvise), or life for a
 * Phyrexian symbol (CR 107.4f).
 */
@Serializable
sealed interface ManaUse {
    /** The mana at [index] of the payer's pool. */
    @Serializable @SerialName("pool") data class Pool(val index: Int) : ManaUse
    /** Activate mana ability [ability] of [source], choosing [color] when it makes a choice; for an ability that makes one
     * colour, [color] names it (telling a dual land's two abilities apart). Null where the choice is of a type of mana and
     * colorless is chosen ("any type that a land you control could produce", CR 106.1b). */
    @Serializable @SerialName("ability") data class Ability(
        val source: ObjectId, val ability: arcanum.engine.view.AbilityOrigin, val color: Color? = null,
        /** What else its activation asks, in order (CR 605.3a): the objects its cost uses (the creature an altar sacrifices), an
         * amount it announces, each colour of a combination. Its own mana is paid from the mana the payment has by then. */
        val answers: List<Answer> = emptyList(),
        /** The colours for the triggered mana abilities it sets off that ask one (CR 605.1b, 605.4a: "an additional one mana of any
         * color"), null for colorless where they ask a type of mana ("one mana of any type that land produced", CR 106.1b), in the
         * order they resolve; one not said here is asked. */
        val triggered: List<Color?> = emptyList(),
        // ogw fix 9
        /** The symbols of its own mana cost paid with 2 life each rather than mana: Phyrexian ones (CR 107.4f) and those an effect lets life pay ("For each {B} in a cost, you may pay
         * 2 life rather than pay that mana"), as its cost has them ("{B}{B}": 4 life); null when mana pays all of it. */
        val lifeFor: arcanum.api.ManaCost? = null,
    ) : ManaUse {
        // ogw fix 9
        /** All the mana the ability itself adds, in its order (null: colorless), without what triggered mana abilities add: "{G}{G}" is two green. For a host to show, so no part of which
         * use this is (equality leaves it out). Said for one paid partly with life ([lifeFor]) and wherever [color] alone doesn't tell it (two mana, mana of two colours); empty otherwise, and where an amount it announces decides it. */
        var adds: List<Color?> = emptyList()
            internal set

        /** This use with [answers] in place of its own. */
        fun answering(answers: List<Answer>): Ability = copy(answers = answers).also { it.adds = adds }

        /** This use with [color] chosen for the next triggered mana ability it sets off. */
        internal fun triggering(color: Color?): Ability = copy(triggered = triggered + color).also { it.adds = adds }
    }
    /** Tap or exile [objects] another way ([arcanum.api.ManaPaymentWay]). */
    @Serializable @SerialName("special") data class Special(val way: arcanum.api.ManaPaymentWay, val objects: List<ObjectId>) : ManaUse
    /** Pay 2 life for the Phyrexian symbol at [symbol] (its index in the cost). */
    @Serializable @SerialName("life") data class Life(val symbol: Int) : ManaUse
}

internal object DecisionIdSerializer : KSerializer<DecisionId> {
    override val descriptor = PrimitiveSerialDescriptor("arcanum.engine.DecisionId", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: DecisionId) = encoder.encodeString(value.value)
    override fun deserialize(decoder: Decoder) = DecisionId(decoder.decodeString())
}
