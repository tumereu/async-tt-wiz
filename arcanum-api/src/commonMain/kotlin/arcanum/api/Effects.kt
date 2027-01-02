package arcanum.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A one-shot effect (CR 610): something done once when a spell or ability resolves.
 *
 * Effects that produce objects name them for later steps ("the exiled card", "cards drawn this way"). An effect that
 * doesn't change the objects' identity has one `bind` (create token, copy, search, reveal, look). An effect that moves
 * objects between zones gives each object a new identity (CR 400.7): `preBind` names them as they were (their last
 * known information, readable but not acted on, CR 608.2h) and `postBind` as they are after the move. Continuous rules are
 * [Mechanic]s; [ApplyMechanics] is the bridge that creates a continuous effect for a [Duration] (CR 611.2).
 * Keyword actions that are shorthand for other effects (investigate, amass, …) are [KeywordAction]s, expanded by the
 * shared table like keywords.
 */
@Serializable
sealed interface Effect {
    /** [source] deals [amount] damage to [to] (CR 120). [to] may hold objects and players. Damage of other amounts it deals at the same time
     * is [also]: one instruction acting on several recipients deals all of it at once, as one damage event (CR 608.2f). */
    @Serializable @SerialName("damage") data class DealDamage(
        val to: Recipients, val amount: Value, val source: Objects,
        /** "This damage can't be prevented" (CR 615.12). */
        val cantBePrevented: Boolean = false,
        /** Names the damage actually dealt, after prevention and replacement ("the damage dealt this way"). */
        val bind: String? = null,
        /** "Excess damage is dealt to that creature's controller instead" (CR 120.4a): the damage to each permanent of [to] beyond what
         * would be lethal (a creature's), its loyalty or its defense is dealt to these instead, worked out before prevention and
         * replacement and dealt in the same damage event. */
        val excessTo: Recipients? = null,
        // vow fixes
        /** Names what this damage was actually dealt to, after prevention and replacement ("a creature dealt damage this way can't block this
         * turn": not one whose damage was all prevented, CR 120.1, 615.1a). soi chunk 06: the objects ([Objects.Bound]) and the players
         * ([Players.Bound], "if a player is dealt damage this way, they discard a card"), those damage was redirected to (CR 614.9) among them. */
        val postBind: String? = null,
        // rna chunk 09
        /** Names the amount [source] is told to deal, [amount] as this damage determines it, before prevention and replacement, for a later
         * "that much" ("deals damage to target player equal to the number of cards that player owns in exile and you gain that much life":
         * that number, even if more or less damage is dealt, CR 608.2h, 615, 614.1a). [bind] names the damage actually dealt instead. */
        val amountBind: String? = null,
        // aer fixes
        /** The other amounts [source] deals in the same damage event: "deals 4 damage to any target and 2 damage to you" is 4 to the target
         * and [also] 2 to you (CR 608.2f). A recipient named by more than one part is dealt their sum. [bind], [postBind], [amountBind],
         * [excessTo] and [cantBePrevented] are about all of the damage. */
        val also: List<DamageTo> = emptyList(),
    ) : Effect {
        /** Every recipient with its amount, in the order written: [amount] to [to], then [also]. */
        val parts: List<DamageTo> get() = listOf(DamageTo(to, amount)) + also
    }
    /** [first] and [second] each deal damage equal to their power to the other (CR 701.14). */
    @Serializable @SerialName("fight") data class Fight(
        val first: Objects, val second: Objects,
        // tla
        /** Names the damage [first] deals to [second] ("If the creature the opponent controls is dealt excess damage this way", read with
         * [Value.Excess]). */
        val bind: String? = null,
    ) : Effect

    @Serializable @SerialName("destroy") data class Destroy(
        val objects: Objects, val noRegeneration: Boolean = false, val preBind: String? = null, val postBind: String? = null,
        // dka
        /** [preBind] and [postBind] name only what was put into a graveyard, tokens too (CR 111.7): "if that artifact is put into a graveyard this way"
         * isn't about one that a replacement effect sent elsewhere (CR 608.2c, 614.6). False: every permanent destroyed, wherever it went. */
        val arrivedOnly: Boolean = false,
    ) : Effect
    /** [by] sacrifices [objects]: only those [by] controls (CR 701.21a: a player can't sacrifice a permanent they don't
     * control), as for "Sacrifice it" (`by = You`) of an object that may have changed controllers since. Null: each
     * permanent's controller sacrifices it (objects a player chose among their own, "its controller sacrifices it"). */
    @Serializable @SerialName("sacrifice") data class Sacrifice(
        val objects: Objects, val preBind: String? = null, val postBind: String? = null, val by: Players? = null,
    ) : Effect
    /** Move [objects] to another zone (exile, return to hand, put onto the battlefield, put into a library, …).
     * [untilLeaves]: "exile … until ~ leaves the battlefield": when that object leaves, the moved cards return at once
     * without using the Stack, and if it has already left, nothing is moved (CR 610.3). */
    @Serializable @SerialName("move") data class Move(
        val objects: Objects, val to: Destination, val untilLeaves: Objects? = null,
        val preBind: String? = null, val postBind: String? = null,
        // snc
        /** With [untilLeaves]: run right after the cards return, the returned objects bound as `returned` ("When an exiled card enters
         * under your control this way, put two +1/+1 counters on it": a reflexive trigger of the return, CR 603.12, 610.3). */
        val whenReturned: Instructions? = null,
        // reaudit7 cr 23
        /** Cards the same action puts on top of their library ("put up to two of them back on top of your library in any order and the rest into your
         * graveyard"; their order is chosen by a following [Reorder]): a shuffle a replacement makes of this move leaves them there (CR 701.24g).
         * cr 51: also those it puts there, or on the bottom, by a following move ("one into your graveyard, and one on the bottom of your library"). */
        val keptOnTop: Objects? = null,
        // vcube
        /** "exile … until an opponent becomes the monarch": when this event happens, the moved cards return at once without using the Stack, wherever
         * the object that moved them is by then; if it has already happened since this ability triggered (or since this spell or ability was put on
         * the Stack), nothing is moved (CR 610.3, 610.3a, b). */
        val untilEvent: EventPattern? = null,
        // hou fixes
        /** [preBind] and [postBind] name only the objects this effect actually put into [to]'s zone: "for each creature exiled this way", "if a permanent
         * was returned this way" aren't about one that a replacement effect sent elsewhere (CR 608.2c, 614.6). False: every object it moved, wherever
         * each went ("its controller", "return that card", CR 400.7j). */
        val arrivedOnly: Boolean = false,
        // soi fixes
        /** Names the objects this effect actually put into [to]'s zone, as they last were before it: "if a Pirate was exiled this way" is about the permanent
         * that was on the battlefield (CR 109.2, 608.2i), not the card in exile, also when the rest of the effect acts on the card ([postBind]) wherever it
         * went ("then return that card to the battlefield", CR 400.7j). */
        val arrivedBind: String? = null,
    ) : Effect
    @Serializable @SerialName("draw") data class Draw(
        val players: Players, val count: Value, val preBind: String? = null, val postBind: String? = null,
        // reaudit2 fixes 05
        /** Names the number of cards [players] are told to draw, [count] as the draw determines it, for a later "that many" ("draw cards
         * equal to its power. If you do, discard that many cards": not its power read again after the draw changed it, CR 608.2h, 121.2). */
        val countBind: String? = null,
    ) : Effect
    /** [players] discard [count] cards matching [filter] of their own choice (or at [random]); or exactly [objects]. When
     * someone else chooses ("You choose a nonland card from it. That player discards that card") it is a [Step.Choose]
     * then `Discard(objects = …)`. */
    @Serializable @SerialName("discard") data class Discard(
        val players: Players, val count: Value, val filter: ObjectFilter, val objects: Objects? = null,
        val random: Boolean = false, val preBind: String? = null, val postBind: String? = null,
    ) : Effect
    @Serializable @SerialName("mill") data class Mill(val players: Players, val count: Value, val preBind: String? = null, val postBind: String? = null) : Effect
    /** [bind] names the cards put on the bottom (scry) or into the graveyard (surveil). */
    @Serializable @SerialName("scry") data class Scry(val players: Players, val count: Value, val bind: String? = null) : Effect
    /** [onTop] names the cards put back on top of the library ("for each card you put on top of your library", CR 701.25a). */
    @Serializable @SerialName("surveil") data class Surveil(val players: Players, val count: Value, val bind: String? = null, val onTop: String? = null) : Effect
    /** [searcher] searches [library]'s [zones] (their library, "and/or graveyard") for up to [max] cards matching
     * [filter], with [differentNames] if they must all have different names; the found cards are named [bind] and moved by
     * a following step. [reveal] shows them (CR 701.23). Any player may be told to search any player's library: "search
     * target opponent's library" is `library = Target`, searcher you; "its controller may search their library" is both
     * that player. */
    @Serializable @SerialName("search") data class Search(
        val library: Players, val filter: ObjectFilter, val max: Value, val reveal: Boolean = false,
        val zones: List<Zone>, val differentNames: Boolean = false, val bind: String? = null,
        val searcher: Players,
        // rvr
        /** The found cards' [Choice.TotalLimit.property] adds up to at most [Choice.TotalLimit.atMost] ("any number of creature cards with
         * total mana value 6 or less", CR 701.23a). */
        val totalAtMost: Choice.TotalLimit? = null,
        // dmu
        /** The found cards each have a different value of this property ("up to four creature cards with different powers", CR 701.23a). */
        val differentIn: NumericProperty? = null,
        // mh3 fixes
        /** "and/or" ("Search your library and/or graveyard"): the searcher chooses which of [zones] to search, one or more; a zone not chosen
         * isn't searched, so a library left alone isn't shuffled ("If you search your library this way, shuffle", [Condition.Searched]) and
         * "whenever a player searches their library" doesn't trigger (CR 701.23a, 701.23f). False: every one of [zones] is searched. */
        val zonesChosen: Boolean = false,
        // reaudit7 cr 23
        /** The fewest cards the instruction lets the searcher find, where they must find cards: cards of a stated quality in a public zone (a
         * graveyard, CR 701.23b), and cards of no stated quality in any zone (701.23d). Null: [max] ("a card", "three cards"); 0 for "up to three
         * cards" and "any number of", 1 for "a card named A and/or a card named B". Cards of a stated quality in a hidden zone needn't be found
         * whatever it says, so a search of hidden zones only for those leaves it null. */
        val min: Value? = null,
    ) : Effect
    /** Shuffle [library]'s library, leaving out [except] (cards just found by a search: "then shuffle and put that card
     * on top", CR 701.24b); the cards left out keep their identity. */
    @Serializable @SerialName("shuffle") data class Shuffle(val library: Players, val except: Objects? = null) : Effect
    /** [chooser] puts [objects] back in any order where they are ("put them back in any order"): not a zone change,
     * they keep their identity (unless they were revealed, CR 701.20d). */
    @Serializable @SerialName("reorder") data class Reorder(val objects: Objects, val chooser: Players) : Effect
    @Serializable @SerialName("reveal") data class Reveal(val objects: Objects, val bind: String? = null) : Effect
    /** [players] look at [objects] (hidden from others); [bind] names them for "from among them". */
    @Serializable @SerialName("look") data class LookAt(val objects: Objects, val players: Players, val bind: String? = null) : Effect

    @Serializable @SerialName("gain-life") data class GainLife(val players: Players, val amount: Value, val bind: String? = null) : Effect
    @Serializable @SerialName("lose-life") data class LoseLife(val players: Players, val amount: Value, val bind: String? = null) : Effect
    @Serializable @SerialName("set-life") data class SetLife(val players: Players, val amount: Value) : Effect

    /** Put [amount] counters of [kind] on each of [objects], or, [distributed], [amount] in total distributed among them
     * as the controller chooses, at least one each ("distribute three +1/+1 counters among any number of creatures you
     * control", CR 608.2d). */
    @Serializable @SerialName("put-counters") data class PutCounters(
        val objects: Objects, val kind: CounterKind, val amount: Value, val distributed: Boolean = false,
        // reaudit2
        /** Names the objects at least one counter was actually put on, not those it couldn't be put on (one that left its zone, or a
         * "can't" or replacement that put none): "If you put +1/+1 counters on five Dragons this way", "put a +1/+1 counter on it. When you
         * do" (CR 609.3, 603.12). */
        val postBind: String? = null,
        // hou chunk 12
        /** The player who puts them, where the words name one ("Target opponent puts a -1/-1 counter on a creature they control", "that player may
         * put a +1/+1 counter on this creature"): "whenever you put" and "if you would put one or more counters" are about that player (CR 122.6,
         * 608.2c). Null: the controller of the spell or ability. */
        val by: Players? = null,
    ) : Effect
    /** Remove [amount] counters of [kind] (any kind when null) from each of [objects]; [bind] names the number removed ("Draw
     * that many cards", dgm); mh3: also from each of [players] ("remove a counter from another target permanent or opponent": a player's
     * counters, CR 122.1). */
    @Serializable @SerialName("remove-counters") data class RemoveCounters(
        val objects: Objects, val kind: CounterKind?, val amount: Value,
        // dgm
        val bind: String? = null,
        // mh3
        val players: Players? = null,
        // rna
        /** [amount] in total from among [objects], not from each, the effect's controller picking each counter where there is a choice
         * ("remove any number of +1/+1 counters from among creatures you control", CR 608.2d); as many as there are when fewer (CR 609.3). */
        val distributed: Boolean = false,
    ) : Effect
    @Serializable @SerialName("player-counters") data class GivePlayerCounters(val players: Players, val kind: CounterKind, val amount: Value) : Effect

    /** Tap [objects]. Only an untapped permanent can be tapped (CR 701.26a); [bind] (pcube) names those that became tapped, for "Tap target
     * creature. When you do, …" (CR 603.12). */
    @Serializable @SerialName("tap") data class Tap(val objects: Objects, val bind: String? = null) : Effect
    /** Untap [objects]. Only a tapped permanent can be untapped (CR 701.26b); [bind] (pcube) names those that became untapped: not one whose
     * untapping was replaced (a stun counter, CR 122.1d, 614.6). */
    @Serializable @SerialName("untap") data class Untap(val objects: Objects, val bind: String? = null) : Effect
    /** Attach an Aura, Equipment or Fortification to an object or player (CR 701.3). */
    @Serializable @SerialName("attach") data class Attach(val objects: Objects, val to: Recipients) : Effect
    /** Transform each of [objects] that can (CR 701.27); [bind] (mid fixes) names those that transformed, for "if this creature didn't
     * transform this way" (CR 701.27d: a permanent that isn't double-faced doesn't). */
    @Serializable @SerialName("transform") data class Transform(val objects: Objects, val bind: String? = null) : Effect
    /** Flip a flip card (CR 710). */
    @Serializable @SerialName("flip") data class Flip(val objects: Objects) : Effect
    /** [players] skip their next turn. */
    @Serializable @SerialName("skip-next-turn") data class SkipNextTurn(val players: Players) : Effect
    /** Turn [objects] face up, putting [counters] on as it is turned (megamorph, CR 702.37b). [x]: the X of the cost it is turned face
     * up for (a morph or disguise cost with {X}, CR 702.37f, 702.168e), which its "When this is turned face up" abilities read
     * ([Value.EventX]). */
    @Serializable @SerialName("turn-face-up") data class TurnFaceUp(
        val objects: Objects, val counters: List<CountersToPut> = emptyList(), val x: Value? = null,
    ) : Effect
    @Serializable @SerialName("turn-face-down") data class TurnFaceDown(val objects: Objects) : Effect
    /** [objects] phase out (CR 702.26); mh2: [untilLeaves], "phase out until this enchantment leaves the battlefield": they don't phase in
     * during untap steps but when that object leaves the battlefield, and if it has already left, nothing phases out (CR 610.3,
     * 702.26b); [bind] names those that phased out ("for each creature that phased out this way"); dmu: [whileYouControl], "It can't
     * phase in for as long as you control this Saga": they don't phase in during untap steps while the effect's controller controls that
     * object, then phase in during their controller's next untap step as usual (CR 502.1, 611.2b, 702.26b). */
    @Serializable @SerialName("phase-out") data class PhaseOut(
        val objects: Objects, val untilLeaves: Objects? = null, val bind: String? = null, val whileYouControl: Objects? = null,
    ) : Effect
    /** mh2: [objects] phase in (CR 702.26c): those [PhaseOut.untilLeaves] holds out, as the object they wait for leaves. */
    @Serializable @SerialName("phase-in") data class PhaseIn(val objects: Objects) : Effect
    /** Put [mark] on [objects], or take it off ([remove], "is no longer suspected"): only on those where it can live ([MarkRules]): a
     * permanent's marks on permanents, "becomes plotted" or "becomes foretold" on a card in exile (CR 702.170c, 702.143d). When it clears
     * and what it gives are in the table too. [cost]: the cost of the mark's keyword the effect gives as it is gained ("It becomes
     * foretold. Its foretell cost is …", CR 702.143d), cast for besides any the card has. */
    @Serializable @SerialName("mark") data class Mark(val objects: Objects, val mark: ObjectMark, val remove: Boolean = false, val cost: Cost? = null) : Effect
    @Serializable @SerialName("designation") data class GiveDesignation(val players: Players, val designation: Designation) : Effect

    /** Create [count] tokens, as one event; [attacking]: what they attack (CR 508.4); [attachedTo]: created attached
     * ("a Role token attached to target creature", CR 303.4f). */
    @Serializable @SerialName("create-token") data class CreateToken(
        val token: TokenSpec, val count: Value, val controller: Players,
        val tapped: Boolean = false, val attacking: AttackTarget? = null, val attachedTo: Recipients? = null,
        val bind: String? = null,
        // afr chunk 08
        /** Counters each token enters with ("The token enters with half that many +1/+1 counters on it"), put on as it enters, so
         * replacements on putting counters see them (CR 122.6, 614.1c); amounts fixed as the effect resolves (CR 608.2h). */
        val counters: List<CountersToPut> = emptyList(),
        // akh chunk 04
        /** Marks each token has as it is created (an embalmed token, CR 702.128b), so the replacements of its own entering see them
         * (CR 614.12). */
        val marks: List<ObjectMark> = emptyList(),
        // bng chunk 05a
        /** The attacking creature each token is created blocking ("a token that's blocking that creature", CR 509.4): not declared as a blocker, so it
         * never "blocked" and restrictions on blocking don't matter (CR 509.4b); not blocking when that creature is no longer attacking, or the
         * token's controller isn't the defending player for it (CR 509.4a). */
        val blocking: Objects? = null,
    ) : Effect
    // dsk gaps
    /** "Copy them" (CR 707.12): a copy of each card of [objects], created in the zone the card is in and owned by
     * [owner], the player instructed to create it (CR 112.2a); named [bind] for the "cast the copies" that follows. A
     * copy of a card isn't a card; in any zone other than the Stack or the battlefield it ceases to exist (CR 704.5e).
     * [times] copies of each card ("Copy that card X times", trk). */
    @Serializable @SerialName("copy-card") data class CopyCard(val objects: Objects, val owner: Players, val bind: String,
        val times: Value = Value.Fixed(1)) : Effect
    // mh2
    /** "Create a copy of the card with the chosen name" (CR 707.12): a copy of the card named by the name choice bound as [name],
     * a card that needn't be in the game, so the host supplies it; made in exile and owned by [owner], named [bind] for "you may
     * cast the copy". Not cast, it ceases to exist (CR 704.5e). */
    @Serializable @SerialName("copy-named-card") data class CopyNamedCard(val name: String, val owner: Players, val bind: String) : Effect
    // mh1 chunk 06b
    /** "Double the value of X" of spells on the Stack (CR 107.3): each spell's X becomes twice its value, which its mana value (CR 202.3e)
     * and the permanent it becomes (CR 107.3m) follow; the mana paid stays as it was. An object not on the Stack is left alone. */
    @Serializable @SerialName("double-x") data class DoubleX(val objects: Objects) : Effect
    /** Copy a spell or ability on the Stack (CR 707.10); [newTargets] lets the copy's controller choose new ones. */
    @Serializable @SerialName("copy-spell") data class CopySpell(
        val objects: Objects, val controller: Players, val newTargets: Boolean, val bind: String? = null,
        // spm
        /** Exceptions to the copy ("copy that spell, except the copy isn't legendary", CR 707.9b, 707.10): part of its copiable
         * values, so the token a permanent spell's copy becomes has them too (CR 707.10c). */
        val except: List<CopyException> = emptyList(),
        // inr chunk 09
        /** "Copy that spell for each other creature they control that the spell could target. Each copy targets a different one of those
         * creatures" (CR 707.10d): one copy for each of these objects, every target of that copy being the object; an object that isn't a legal
         * target for each target of the spell gets no copy. Null: one copy. */
        val forEachCouldTarget: Objects? = null,
    ) : Effect
    /** Counter a spell or ability (CR 701.6); "unless its controller pays" is a [Step.Pay] by that player and a
     * [Step.If] that counters when they didn't (CR 118.12a). */
    @Serializable @SerialName("counter") data class Counter(val objects: Objects) : Effect
    @Serializable @SerialName("add-mana") data class AddMana(val mana: ManaProduction, val players: Players) : Effect

    /** Create a continuous effect (CR 611.2): [mechanics] apply to [affects] for [duration]. It becomes an effect
     * object. Each mechanic that changes characteristics or control locks in its affected objects when created; rule
     * changes keep applying to new objects; numbers, choices ("the colour of your choice") and named objects are fixed
     * at creation (CR 611.2c, 608.2h). Gaining control is [Mechanic.ControlledBy] here. [uses]: a replacement shield that
     * ends after applying that many times ("the next time …"); the effect object counts down (rna: also
     * [Mechanic.AdaptsAsThoughNoCounters], used by the next adapt, CR 701.46a; rna chunk 07b: also [Mechanic.SkipStep], "that player skips
     * their next untap step", and m12 [Mechanic.SkipCombatPhase]: used by each such step or phase of that player it skips, CR 614.10a). Giant Growth: +3/+3 to the target until end of
     * turn. */
    @Serializable @SerialName("apply") data class ApplyMechanics(
        /** Null for mechanics with their own scope (prevention, replacement, cost change, "damage can't be prevented":
         * Fog, "spells cost {1} more this turn"); they change the rules of the game (CR 611.2c). */
        val mechanics: List<Mechanic>, val affects: Affected?, val duration: Duration, val uses: Int? = null,
        // neo fixes
        /** With [uses]: each use is one event, covering every object of the event it applies to ("the next time one or more enchantment
         * creatures you control enter this turn, each enters with two additional +1/+1 counters on it": all of them, CR 614.1, 616.1). */
        val perEvent: Boolean = false,
    ) : Effect
    /** "Prevent the next [amount] damage that would be dealt to [to] this turn" (CR 615.7): a shield effect object
     * whose amount goes down by the damage it prevents. [from] limits the sources ("by a source of your choice"). */
    @Serializable @SerialName("prevent-damage") data class PreventDamage(
        val to: Recipients, val amount: Value, val from: ObjectFilter, val duration: Duration,
        // rvr
        /** "The next [amount] damage that would be dealt to [to] this turn is dealt to [redirectTo] instead": a redirection shield (a
         * replacement effect, CR 614.9; not prevention, so damage that can't be prevented is still redirected) with the same countdown:
         * up to the amount left of each damage event goes to [redirectTo], the rest stays. It does nothing while [to] or [redirectTo]
         * isn't a creature, planeswalker or battle on the battlefield, or a player in the game (CR 614.9). Fixed as it resolves. */
        val redirectTo: Recipients? = null,
        // ths
        /** True: only combat damage, false: only noncombat damage, null: any ("the next 1 combat damage", CR 510.2); other damage passes and
         * leaves the shield's amount as it is. */
        val combat: Boolean? = null,
        // bng
        /** "If damage is prevented this way, …": what the shield also does right after each damage event it prevented some of, without the Stack
         * (CR 615.5), once for all it prevented of that event's damage (CR 615.13), the number named [bind] ([Value.Bound]; also the event's amount,
         * [Value.EventAmount]). It isn't done when nothing was prevented: damage that can't be prevented leaves the shield as it is (CR 615.12).
         * It may read what the spell or ability making the shield named, its targets included. Not with [redirectTo], which prevents nothing. */
        val additional: Instructions? = null,
        /** Names the damage prevented of that event, for [additional]. */
        val bind: String? = null,
        // avr
        /** The shield covers whoever and whatever matches as the damage would be dealt, permanents that come later too ("you and/or permanents you
         * control"): one shield for all of them (CR 615.7), not fixed as it resolves (CR 611.2c). Then [to] names nobody. */
        val covers: RecipientFilter? = null,
    ) : Effect
    /** Remove [objects] from combat (CR 506.4). */
    @Serializable @SerialName("remove-from-combat") data class RemoveFromCombat(val objects: Objects) : Effect
    /** Remove all damage marked on [objects]. */
    @Serializable @SerialName("remove-damage") data class RemoveAllDamage(val objects: Objects) : Effect
    /** "At the beginning of the next end step, …" (CR 603.7): a trigger created now, an effect object. It triggers once
     * (the next time its event happens), ending unused when its [duration] ends ("the next instant you cast this turn");
     * with [repeats], every time during [duration] ("this turn, whenever …", CR 603.7b). The objects it refers to are
     * fixed when it is created (CR 603.7c), as are announced values and earlier binds; values it computes are read when
     * it resolves (608.2h). */
    @Serializable @SerialName("delayed-trigger") data class CreateDelayedTrigger(
        val trigger: Trigger, val instructions: Instructions, val duration: Duration? = null, val repeats: Boolean = false,
        // eoe
        /** Triggers only in a later turn than the one it was created in ("at the beginning of the end step on your next turn"). */
        val laterTurn: Boolean = false,
        // dmr
        /** Triggers only during the extra turn an [ExtraTurn] named [inTurn] ("that turn's end step"), never if that turn isn't taken. */
        val inTurn: String? = null,
        // znr
        /** Triggers only during the additional phase an [ExtraCombat] named [inPhase] ("At the beginning of that combat",
         * CR 500.8, 603.7), never if that phase doesn't happen. */
        val inPhase: String? = null,
        // grn
        /** An intervening "if" ("At the beginning of the next end step, if any of those cards remain exiled, …"): when its event
         * happens it triggers only if this holds, and does nothing as it resolves unless it still does (CR 603.4); either way that
         * event was its next one (CR 603.7b). */
        val interveningIf: Condition? = null,
        // ths fixes 2
        /** What the delayed trigger says, where no printed words do: a keyword's or keyword action's (CR 603.7a, "Sacrifice this creature at end of
         * combat."). Null: the sentence of the creating ability's printed text that says it. */
        val text: String? = null,
    ) : Effect
    /** Unattach [objects] from what they are attached to (CR 701.3d). */
    @Serializable @SerialName("unattach") data class Unattach(val objects: Objects) : Effect
    /** Roll a [sides]-sided die [count] times; [bind] names the result (read with [Value.Bound]). Answered by the host
     * (D25). */
    @Serializable @SerialName("roll-die") data class RollDie(val sides: Int, val count: Int, val players: Players, val bind: String? = null,
        // afr
        /** The roll's own modifier, added to the natural result ("Roll a d20 and subtract the number of cards in your hand" is
         * `Times(hand size, -1)`): [bind] names the result after it (CR 706.2). Null: none, the result is the natural result. */
        val modifier: Value? = null,
    ) : Effect
    /** Flip a coin; [bind] names whether it was won ([Condition.WonFlip]). Answered by the host (D25). */
    @Serializable @SerialName("flip-coin") data class FlipCoin(
        val players: Players, val bind: String? = null,
        // mh2
        /** Flip this many coins at once ("Flip that many coins", CR 705); null: one. [bind] then names all of them, read with
         * [Value.FlipsWon] and [Value.FlipsLost]. */
        val count: Value? = null,
        // dom chunk 03
        /** False: the effect cares only whether each coin comes up heads or tails ("If both coins come up heads", "for each coin that comes
         * up heads"): nobody calls the flip, so no player wins or loses it (CR 705.2) and no "whenever you win a coin flip" ability
         * triggers. [bind] then reads heads as won ([Condition.WonFlip], [Value.FlipsWon]) and tails as lost ([Value.FlipsLost]). */
        val called: Boolean = true,
        // rna
        /** "Flip a coin until you lose a flip" (CR 705): one coin after another, as long as each is won; [bind] then names all of them, read
         * with [Value.FlipsWon] (the flips won before the lost one) and [Value.FlipsLost] (one). */
        val untilLost: Boolean = false,
        // cr 12
        /** One coin for each of these objects, all flipped together ("flip a coin for each creature", CR 705.1), instead of [count]:
         * [headsBind] and [tailsBind] name the objects whose coin came up heads (or was won) and tails (or was lost). */
        val forEach: Objects? = null, val headsBind: String? = null, val tailsBind: String? = null,
    ) : Effect
    /** Exchange control of [first] and [second] (CR 701.12); nothing happens unless both can be exchanged (701.12a). */
    @Serializable @SerialName("exchange-control") data class ExchangeControl(val first: Objects, val second: Objects) : Effect
    /** Move [amount] counters of [kind] (any kind when null) from [from] onto [to]; none when they are the same object, [to] can't have them
     * put on it or either has left the battlefield (CR 122.5); "put its counters on" is [PutCountersOf]. */
    @Serializable @SerialName("move-counters") data class MoveCounters(
        val from: Objects, val to: Objects, val kind: CounterKind?, val amount: Value,
        // ltr chunk 03
        /** Kinds of counter already on these objects aren't moved ("a counter of each kind not on Goldberry", CR 122.5). */
        val exceptKindsOn: Objects? = null,
        /** The effect's controller chooses which counters on [from] to move, at least [amount] of them in all ("Move one or more
         * counters from …"); [amount] is then that minimum. */
        val chosen: Boolean = false,
        /** Names the number of counters moved ("If you do": at least one, CR 608.2c). */
        val bind: String? = null,
        // mh3 chunk 11
        /** With [kind] null: [amount] counters in all rather than [amount] of each kind, each of a kind on [from] the effect's controller
         * chooses ("Move a counter from target permanent you control onto a second target permanent", CR 122.1, 608.2d). */
        val inAll: Boolean = false,
    ) : Effect
    /** "Change the target of target spell or ability" / "you may choose new targets for it" (CR 115.7). */
    @Serializable @SerialName("change-targets") data class ChangeTargets(
        val objects: Objects, val chooser: Players, val optional: Boolean,
        /** The new target when the text fixes it ("change a target of target spell or ability to this creature", CR 115.7b). */
        val to: Objects? = null,
        // mh2
        /** The new targets are chosen at random among the legal ones ("reselect the targets at random", CR 115.7d); [chooser] doesn't choose. */
        val atRandom: Boolean = false,
        /** What the new targets can't be ("The new targets can't be you or a permanent you control"); null: no such limit. */
        val notTo: RecipientFilter? = null,
    ) : Effect
    /** "[separator] separates [objects] into two piles; [chooser] chooses one" (Fact or Fiction style); [chosenBind] and
     * [otherBind] name the piles. */
    @Serializable @SerialName("two-piles") data class SeparatePiles(
        val objects: Objects, val separator: Players, val chooser: Players, val chosenBind: String? = null, val otherBind: String? = null,
        // hob
        /** One pile is face down and one face up ("separate them into a face-down pile and a face-up pile"): only the face-up
         * pile's cards are shown to the chooser and the other players. */
        val faceDownPile: Boolean = false,
    ) : Effect
    /** Keep [objects] on the source as card memory under [key] (CR 607 linked abilities: "exiled with ~"). */
    /** Keep [objects] as card memory of the source under [key], added to what is already kept there ("exiled with ~"
     * covers every card it ever exiled, CR 607.2a); [replace] starts over. [on] (stx fixes) keeps them on those objects instead of the source: a
     * token the same ability created keeps the card it exiled, read by the token's own ability as "the exiled card" (Hofri Ghostforge, CR 607.2a,
     * 400.7). */
    @Serializable @SerialName("remember") data class Remember(val key: String, val objects: Objects, val replace: Boolean = false,
        val on: Objects? = null) : Effect
    /** Forget [objects] under [key], or everything kept there when null. */
    @Serializable @SerialName("forget") data class Forget(val key: String, val objects: Objects? = null) : Effect
    // mid
    /** Note the number [value] as card memory of the source under [key], replacing what was noted there before, read later as
     * [Value.Remembered] ("As this enchantment enters, note your life total", "Then note your life total": the source keeps the last
     * number noted for it, a new object noting afresh, CR 607.1, 400.7). */
    @Serializable @SerialName("note") data class Note(val key: String, val value: Value) : Effect

    /** [players] each take an extra turn after this one (CR 500.7); [mark] (dmr) names that turn, so a delayed trigger can wait for it
     * ("At the beginning of that turn's end step", [CreateDelayedTrigger.inTurn]). */
    @Serializable @SerialName("extra-turn") data class ExtraTurn(val players: Players, val mark: String? = null) : Effect
    // fin
    /** "End the turn" (CR 725.1): every spell and ability on the Stack is exiled (this one included), then the turn goes on from its cleanup
     * step (CR 514), with no other phases or steps in between. */
    @Serializable @SerialName("end-turn") data object EndTurn : Effect
    // vow
    /** "It becomes night" ([night]) or "It becomes day" (CR 732.1): the game gets that designation; from the other one this is "day becomes
     * night" or "night becomes day" (CR 732.1a), and daybound and nightbound permanents transform to match (CR 702.145c, f). */
    @Serializable @SerialName("day-night") data class BecomeDayOrNight(val night: Boolean) : Effect
    /** "There is an additional [step] after this step" (CR 500.9): the step happens again right after the current one. */
    @Serializable @SerialName("additional-step") data class AdditionalStep(
        val step: TurnStep,
        // otj
        /** "[count] additional upkeep steps after this phase" (CR 500.10): each a phase of its own made after the current phase, holding only
         * [step] (the phase's other steps are skipped, CR 500.11). False: right after the current step. */
        val afterPhase: Boolean = false,
        /** How many such steps; counted as the effect happens. */
        val count: Value = Value.Fixed(1),
    ) : Effect
    // mh3
    /** "There is an additional beginning phase after this phase" (CR 500.8): an additional phase, named by its first step ([TurnStep.Untap]:
     * a beginning phase), right after the phase under way, before phases added earlier. */
    @Serializable @SerialName("additional-phase") data class AdditionalPhase(val firstStep: TurnStep) : Effect
    /** An additional combat phase after this one, followed by an additional main phase when [followedByMain] (CR 500.8). */
    @Serializable @SerialName("extra-combat") data class ExtraCombat(
        val untapAttackers: Boolean = false, val followedByMain: Boolean = false,
        // tla
        /** Only creatures matching this can attack during that combat phase ("Only land creatures can attack during that combat
         * phase"); null: any. */
        val onlyAttackers: ObjectFilter? = null,
        // znr
        /** Names the added combat phase ("that combat"), unique in this game, for a delayed trigger waiting for it
         * ([CreateDelayedTrigger.inPhase]); null: unnamed. */
        val mark: String? = null,
    ) : Effect
    /** [first] and [second] exchange life totals (CR 701.12c). [lostBind] names the life [first] lost by it, after replacement effects ("If
     * you lost life this way, draw that many cards"); 0 when they lost none. */
    @Serializable @SerialName("exchange-life") data class ExchangeLife(val first: Players, val second: Players, val lostBind: String? = null) : Effect
    // inr
    /** "Exchange target opponent's life total with this creature's toughness" (CR 701.12g): [player]'s life total becomes
     * [creature]'s [property] ([NumericProperty.Power] or [NumericProperty.Toughness]), gained or lost, and a continuous
     * effect sets that [property] to the player's previous life total (layer 7b, CR 613.4b), for as long as the creature
     * stays. Nothing happens unless both are there (CR 701.12a). */
    @Serializable @SerialName("exchange-life-with-stat") data class ExchangeLifeWithStat(
        val player: Players, val creature: Objects, val property: NumericProperty,
    ) : Effect
    /** [mechanics] apply to the spell [objects] and to the permanent it becomes (CR 400.7d): "that creature enters with
     * two additional +1/+1 counters", "it can't be countered". Inside [mechanics], [Objects.Affected] is the spell and the
     * permanent it becomes; values are fixed when this effect happens (CR 608.2h). Mana riders use the same idea
     * ([ManaProduction.spellGets]). */
    @Serializable @SerialName("spell-gets") data class SpellGets(
        val objects: Objects, val mechanics: List<Mechanic>,
        /** How long it lasts ("until you lose control of the spell or the permanent it becomes"); null: for good. */
        val duration: Duration? = null,
    ) : Effect
    @Serializable @SerialName("win") data class WinGame(val players: Players) : Effect
    @Serializable @SerialName("lose") data class LoseGame(val players: Players) : Effect
    /** [caster] casts [objects] now ([how] play: a land is played instead, CR 305.1), without paying their mana cost or by paying
     * [cost]; [bind] names the resulting spell ("If that spell would be put into your graveyard, exile it instead"). */
    @Serializable @SerialName("cast") data class Cast(
        val objects: Objects, val how: PlayKind, val withoutPaying: Boolean = false, val cost: Cost? = null,
        val bind: String? = null, val caster: Players,
        /** Only if the resulting spell matches ("if the resulting spell's mana value is less", cascade, CR 702.85a). */
        val resultingSpell: ObjectFilter? = null,
        /** "Cast it transformed": a transforming double-faced card cast with its back face up (a Siege, CR 310.12b, 712.8a). */
        val transformed: Boolean = false,
        // fin
        /** "and mana of any type can be spent to cast that spell" (CR 601.2h). */
        val manaAsAnyType: Boolean = false,
        // neo fixes
        /** "You may cast a creature spell from among …": [caster] chooses up to this many of [objects] to cast, among those that would
         * become a spell matching [resultingSpell]; a card exiled face down is judged as the spell it would be, and is among them only
         * if [caster] may look at it (CR 406.3b). Null: each of [objects] is cast, unless [anyNumber]. */
        val upTo: Int? = null,
        // stx
        /** "It costs {4} less to cast this way": a change to the total cost of the spell cast by this effect (CR 601.2f). */
        val costChange: CostChange? = null,
        // reaudit fixes 12
        /** "You may cast any number of spells … from among …": [caster] chooses any number of [objects] to cast, judged as [upTo] judges
         * them; [upTo] isn't used (CR 608.2g). */
        val anyNumber: Boolean = false,
        /** "… spells with total mana value 6 or less": the spells cast have [Choice.TotalLimit.property] adding up to at most
         * [Choice.TotalLimit.atMost], each spell's own on the Stack, the face or half it is cast as (CR 601.3e, 709.3a, 712.8c, 716.3a);
         * [caster] then chooses and casts them one at a time, each within what is left (CR 608.2g). */
        val totalAtMost: Choice.TotalLimit? = null,
        // cr 02
        /** The keyword whose cost [cost] is (madness, CR 702.35a-b; miracle, CR 702.94a): the spell was cast for that keyword's cost ("if
         * this spell's madness cost was paid", [Condition.Paid]). */
        @Serializable(with = KeywordKindSerializer::class) val keyword: KeywordKind? = null,
        // cr 42
        /** "You may cast a spell from each opponent's graveyard": at most one of [objects] for each of their owners; [caster] then chooses and
         * casts them one at a time, in the order they choose (CR 608.2g). With [anyNumber]. */
        val onePerOwner: Boolean = false,
    ) : Effect
    /** "When you do, …" (CR 603.12): a reflexive triggered ability, put on the Stack as its own item, targets chosen
     * then. Placed inside a [Step.If] on what was done. It triggers once per time the action is taken, but only once
     * for a cost paid several times (603.12a). */
    @Serializable @SerialName("reflexive-trigger") data class ReflexiveTrigger(val instructions: Instructions) : Effect
    /** "Reveal cards from the top of [library]'s library until you reveal [count] cards matching [filter]" (cascade,
     * discover too): [foundBind] names the matching cards, [restBind] the other cards turned over. [into]: each card is
     * put there as it is turned over ("exile cards from the top until you exile a nonland card"), and one a replacement effect sent
     * elsewhere is neither found nor one of the others, so it goes on (CR 614.6); null: revealed in
     * place ([reveal] false: looked at only by the player). */
    @Serializable @SerialName("reveal-until") data class RevealUntil(
        val filter: ObjectFilter, val library: Players, val count: Value,
        val reveal: Boolean, val into: Zone? = null, val foundBind: String? = null, val restBind: String? = null,
        // sos
        /** Instead of [count] matching cards: until the matching cards turned over have [Total.property] adding up to at least
         * [Total.atLeast] ("exile cards from the top of your library until you exile cards with total mana value 4 or greater"); every
         * card turned over is then found ([foundBind]), [count] isn't used. */
        val totalAtLeast: Total? = null,
    ) : Effect
    /** Create an emblem (CR 114) with [abilities] in the command zone of [players]; "you" in them is its owner, and the
     * names and choices they use are fixed when it is created. */
    /** Pair [objects] (one object) with one of [with] its controller chooses (soulbond, CR 702.95a): only creatures on the battlefield
     * under the controller of the ability, both unpaired; otherwise neither becomes paired (702.95c). */
    @Serializable @SerialName("pair") data class Pair(val objects: Objects, val with: Objects) : Effect
    /** "Exile [card] haunting [creature]" (haunt, CR 702.55a, b): the card, in a graveyard, is exiled and haunts the creature, kept as
     * the exiled card's memory under the haunt keyword's id ("the creature it haunts" is [Objects.LinkedTo] haunt). */
    @Serializable @SerialName("haunt") data class Haunt(val card: Objects, val creature: Objects) : Effect
    @Serializable @SerialName("emblem") data class CreateEmblem(val abilities: List<Ability>, val players: Players) : Effect
    /** A keyword action; [bind] names what it acted on ("the beheld card", "the evidence collected"). The player performing the instructions does it: the
     * controller, or the player a loop over players or a "may" is at ("each player investigates"). [by]: the player who does it where the text names
     * another ("each opponent may discard a card. If they don't, you incubate 2", CR 608.2c). */
    @Serializable @SerialName("keyword-action") data class Action(val action: KeywordAction, val bind: String? = null, val by: Players? = null) : Effect
    /** [objects]'s class level becomes [level] (CR 717.2a); a level is a designation any permanent can have (717.2b). */
    @Serializable @SerialName("set-class-level") data class SetClassLevel(val objects: Objects, val level: Int) : Effect
    /** "Unlock a locked door of [objects]" (CR 709.5f): for each of [objects] with a locked half, [chooser] chooses one of
     * its locked halves (or [door] only, when given: the unlock special action of CR 709.5e) and it gets that half's
     * unlocked designation ([ObjectMark.Unlocked]); [bind] names the permanents unlocked. Unlocking triggers "when you
     * unlock this door" (709.5h). */
    @Serializable @SerialName("unlock-door") data class UnlockDoor(
        val objects: Objects, val chooser: Players, val door: Door? = null, val bind: String? = null,
    ) : Effect
    /** "Lock a door of [objects]" (CR 709.5g): [chooser] chooses an unlocked half of each and it loses that half's
     * unlocked designation. */
    @Serializable @SerialName("lock-door") data class LockDoor(val objects: Objects, val chooser: Players) : Effect
    /** Put on each of [objects] the counters [of] has: every kind, as many of each ("put those counters on up to one
     * target creature"), read as [of] last existed when it has left (CR 608.2h). Nothing is removed from [of]; moving
     * counters is [MoveCounters]. */
    @Serializable @SerialName("put-counters-of") data class PutCountersOf(val objects: Objects, val of: Objects) : Effect
    // ltr chunk 11
    /** Put on each of [objects] one counter of each kind the triggering event put ("put one of each of those kinds of counters on up to
     * one other target creature", CR 122.1). */
    @Serializable @SerialName("put-event-counter-kinds") data class PutEventCounterKinds(val objects: Objects) : Effect
    // snc chunk 08
    /** "For each kind of counter among [among], put a counter of that kind on either of [onto]": the kinds on [among] as it resolves, then
     * one counter of each kind on one of [onto] the controller chooses for that kind (CR 122.1, 608.2d). */
    @Serializable @SerialName("put-counter-kinds-among") data class PutCounterKindsAmong(val among: Objects, val onto: Objects) : Effect
    // msh
    /** For each kind of counter on each of [recipients], give it another counter of that kind ("For each kind of counter on
     * target permanent or player, give that permanent or player another counter of that kind"; as proliferate does for
     * each permanent and player chosen, CR 701.34a). [orRemove] (neo chunk 09): for each kind, the controller chooses instead whether to put
     * another counter of that kind or remove one ("put another counter of that kind on it or remove one from it", CR 122.1, 608.2d). */
    @Serializable @SerialName("one-more-of-each-kind") data class OneMoreCounterOfEachKind(val recipients: Recipients, val orRemove: Boolean = false) : Effect
    // one
    /** The controller chooses a kind of counter on each of [recipients] and gives it another counter of that kind ("choose a counter on
     * target permanent. Put an additional counter of that kind on that permanent", CR 122.1, 122.6); one with no counters gets none. */
    @Serializable @SerialName("one-more-of-chosen-kind") data class OneMoreCounterOfChosenKind(val recipients: Recipients) : Effect
    /** "Increase your speed by [amount]" (CR 702.179c): a player with no speed gets that speed; speed is at most 4. */
    @Serializable @SerialName("increase-speed") data class IncreaseSpeed(val players: Players, val amount: Value) : Effect
    // dft
    /** "Reduce [players]'s speed by [amount]. This effect can't reduce their speed below [atLeast]." (CR 702.179): a player with no speed
     * keeps none, and one already at or below [atLeast] keeps their speed. */
    @Serializable @SerialName("reduce-speed") data class ReduceSpeed(val players: Players, val amount: Value, val atLeast: Int) : Effect
    /** [controller] controls [players] during their next turn: makes every decision they could make, seeing what they could see
     * (CR 724.1, 724.2; "you control target opponent during their next turn"). */
    @Serializable @SerialName("control-next-turn") data class ControlNextTurn(
        val players: Players, val controller: Players,
        // tla
        /** Only during their next combat phase ("you control target opponent during their next combat phase", CR 724.2). */
        val combatPhase: Boolean = false,
        // inr
        /** "After that turn, that player takes an extra turn" (CR 500.7): the extra turn comes directly after the controlled turn. */
        val thenExtraTurn: Boolean = false,
    ) : Effect
}

/** Who or what receives damage or an attachment: objects, players, or both; [target] is everything chosen for that
 * target slot, objects and players ("any target"). */
@Serializable
data class Recipients(val objects: Objects? = null, val players: Players? = null, val target: String? = null)

/** [amount] damage to [to]: one part of the damage an [Effect.DealDamage] deals at once ([Effect.DealDamage.also]). */
@Serializable
data class DamageTo(val to: Recipients, val amount: Value)

/** Where [Effect.Move] puts things (CR 400.7): the owner's zone of that kind. */
@Serializable
data class Destination(
    val zone: Zone,
    /** Library position counted from 0 at the top ("third from the top" = 2); -1 = bottom. */
    val libraryPosition: Int? = null,
    val tapped: Boolean = false,
    val faceDown: Boolean = false,
    /** Onto the battlefield under this player's control; null = the player putting it there (CR 110.2a). "Under its
     * owner's control" is [Players.OwnerOf]. */
    val controller: Players? = null,
    /** Onto the battlefield attached to … (an Aura returned to the battlefield). */
    val attachedTo: Recipients? = null,
    /** Onto the battlefield transformed / with its back face up. */
    val transformed: Boolean = false,
    /** Put into the library in a random order (several cards), or (frf) into another zone as a shuffled face-down pile (CR 701.24a): the names
     * [Effect.Move] gives the moved objects list them in that order, so nothing done with them afterwards follows the order they had. */
    val randomOrder: Boolean = false,
    /** Enters the battlefield with these counters ("return it with a -1/-1 counter on it", CR 122.6). */
    val counters: List<CountersToPut> = emptyList(),
    /** Onto the battlefield attacking ([attacking] = what it attacks; null = not attacking). Not declared as an
     * attacker, so "whenever attacks" doesn't trigger (CR 508.4). */
    val attacking: AttackTarget? = null,
    // dsk gaps
    /** What the instruction says the permanent is as it enters ("return it to the battlefield … It's an enchantment."):
     * a continuous effect that applies as it enters the battlefield, not after (CR 611.2e), so its enters triggers and
     * state-based actions see it. */
    val entersAs: List<Mechanic> = emptyList(),
    // rvr
    /** Onto the battlefield blocking [blocking] (an attacking creature, "put … onto the battlefield blocking that creature"). Not
     * declared as a blocker, so "whenever blocks" doesn't trigger, but "becomes blocked by a creature" does (CR 509.3d, 509.4); if
     * that creature is no longer attacking, or its controller isn't the defending player for it, it isn't blocking (CR 509.4a). */
    val blocking: Objects? = null,
    // lci
    /** Names bound earlier in the ability (by a cost's `remember` or a step) whose objects the permanent keeps as its card memory
     * under the same names as it enters ("the exiled cards used to craft it", CR 702.167c, 607.2a). */
    val keeps: List<String> = emptyList(),
    // m19
    /** With [faceDown] onto the battlefield: the characteristics the instruction lists for the face-down permanent ("They're 5/5
     * artifact creatures."), its only ones and its copiable values while it stays face down (CR 708.2); null: a 2/2 creature with no
     * text, name, subtypes or mana cost (CR 708.2a). */
    val faceDownAs: FaceDefinition? = null,
    // vcube chunk 04
    /** Into the library just beneath this many cards from its top ("just beneath the top X cards of that library", 0: on top), in place of
     * [libraryPosition]; on the bottom of a library with no more cards than that (CR 401.7). */
    val beneathTop: Value? = null,
)

/** [amount] counters of [kind]. */
@Serializable
data class CountersToPut(val kind: CounterKind, val amount: Value)

/** What token to create (CR 111). */
@Serializable
sealed interface TokenSpec {
    /** A token described by its characteristics ("a 1/1 white Soldier creature token with flying"). Its name, when the
     * text gives none, is its subtypes plus "Token" ("Soldier Token", CR 111.4); its colour is written as a colour
     * indicator. [power]/[toughness] set computed values ("an X/X Ooze token"), fixed when created and part of its
     * copiable values (CR 707.2). [triggeredAbilitiesOf] (afr fixes): the token also has every triggered ability of these objects as
     * they are when it is created ("with indestructible and all triggered abilities of the exiled cards"), part of its copiable values
     * (CR 111.3, 707.2). */
    @Serializable @SerialName("defined") data class Defined(
        val face: FaceDefinition, val power: Value? = null, val toughness: Value? = null, val triggeredAbilitiesOf: Objects? = null,
    ) : TokenSpec
    /** A predefined token (CR 111.10) by name; [PredefinedTokens] holds the definitions it knows. */
    @Serializable @SerialName("predefined") data class Predefined(val name: String) : TokenSpec
    /** A token that's a copy of [objects] (CR 707), with the exceptions [except] (CR 707.9b). An object the same instructions moved from the battlefield is
     * copied as it last existed there ("a copy of that creature", CR 608.2h), but with [asCard] ("Exile target land. Create a token that's a copy of that
     * card.") as the card it became: a double-faced card in exile has only its front face's characteristics (CR 712.8a). */
    @Serializable @SerialName("copy") data class CopyOf(val objects: Objects, val except: List<CopyException> = emptyList(), val asCard: Boolean = false) : TokenSpec
}

/** What something put onto the battlefield attacking attacks (CR 508.4). */
@Serializable
sealed interface AttackTarget {
    /** Its controller chooses a player, planeswalker or battle it could attack ("tapped and attacking"). */
    @Serializable @SerialName("chosen") data object Chosen : AttackTarget
    /** The same player, planeswalker or battle [objects] is attacking (ninjutsu, myriad: "attacking that player"). */
    @Serializable @SerialName("same-as") data class SameAs(val objects: Objects) : AttackTarget
    /** These ("attacking that opponent"). */
    @Serializable @SerialName("these") data class These(val recipients: Recipients) : AttackTarget
    /** [players] or a planeswalker they control, as the attacking creature's controller chooses (myriad: "attacking that player or a
     * planeswalker they control", CR 702.116a, 508.4). */
    @Serializable @SerialName("player-or-their-planeswalker") data class PlayerOrTheirPlaneswalker(val players: Players) : AttackTarget
}

/** What [KeywordAction.Double] doubles. */
@Serializable
sealed interface Doubled {
    @Serializable @SerialName("counters") data class Counters(val objects: Objects, val kind: CounterKind?) : Doubled
    @Serializable @SerialName("life") data class Life(val players: Players) : Doubled
    @Serializable @SerialName("power") data class Power(val objects: Objects) : Doubled
    @Serializable @SerialName("mana") data class Mana(val players: Players) : Doubled
}

/** Keyword actions (CR 701) that are shorthand for other effects; the shared table expands them. Actions with their
 * own effect type above (destroy, scry, mill, fight, …) are not repeated here. */
@Serializable
sealed interface KeywordAction {
    /** Investigate [count] times ("investigate twice", "that many times"): one after another, each creating its own Clue token (CR 701.16a). Another
     * player who does so several times: a [Step.Repeat] of a joint loop ([Step.ForEach.together]) with one investigation in it. */
    @Serializable @SerialName("investigate") data class Investigate(val count: Value) : KeywordAction
    @Serializable @SerialName("proliferate") data object Proliferate : KeywordAction
    @Serializable @SerialName("populate") data object Populate : KeywordAction
    @Serializable @SerialName("explore") data class Explore(val objects: Objects) : KeywordAction
    @Serializable @SerialName("amass") data class Amass(val subtype: Subtype, val count: Value) : KeywordAction
    /** mom chunk 03: "Incubate N" (CR 701.53a): create an Incubator token ([PredefinedTokens], double-faced, CR 111.10i) that enters the
     * battlefield with [count] +1/+1 counters on it. The bind of [Effect.Action] names the token. */
    @Serializable @SerialName("incubate") data class Incubate(val count: Value) : KeywordAction
    @Serializable @SerialName("connive") data class Connive(val objects: Objects, val count: Value) : KeywordAction
    /** "Discover N" (CR 701.57a). [Effect.Action.bind] names the discovered card (CR 701.57c: the last card exiled, if its mana value is N
     * or less, whether it was cast or put into a hand); it names nothing when there was none. */
    @Serializable @SerialName("discover") data class Discover(val count: Value) : KeywordAction
    /** "Venture into the dungeon" (CR 701.49a–c). */
    @Serializable @SerialName("venture") data object Venture : KeywordAction
    /** "Venture into [quality]" (CR 701.49d: "venture into Undercity"): a new dungeon is one of [dungeons]. */
    @Serializable @SerialName("venture-into") data class VentureInto(val dungeons: ObjectFilter) : KeywordAction
    /** Manifest the top [count] cards of the acting player's library one at a time (CR 701.40a, e), or (mh3) the cards [cards]
     * instead ("each manifest two cards from their hands"), each under its owner's control. */
    @Serializable @SerialName("manifest") data class Manifest(val count: Value, val cards: Objects? = null) : KeywordAction
    /** "[Players] manifest(s) dread" (CR 701.62a): look at the top two cards of their library, manifest one of them
     * (CR 701.40a: onto the battlefield face down as a 2/2 creature, [ObjectMark.Manifested]) and put the other into
     * their graveyard. The bind of [Effect.Action] names the manifested permanent ("that creature"). Triggers "whenever
     * you manifest dread" once it is done (701.62b). */
    @Serializable @SerialName("manifest-dread") data class ManifestDread(val players: Players) : KeywordAction
    @Serializable @SerialName("monstrosity") data class Monstrosity(val count: Value) : KeywordAction
    @Serializable @SerialName("adapt") data class Adapt(val count: Value) : KeywordAction
    @Serializable @SerialName("goad") data class Goad(val objects: Objects) : KeywordAction
    @Serializable @SerialName("learn") data object Learn : KeywordAction
    /** Double counters, life, power, or mana (CR 701.10). */
    @Serializable @SerialName("double") data class Double(val what: Doubled) : KeywordAction
    @Serializable @SerialName("bolster") data class Bolster(val count: Value) : KeywordAction
    /** "Support N" (CR 701.41a): put a +1/+1 counter on each of up to N (other, on a permanent) target creatures, the targets of
     * [slot] declared in the enclosing [Instructions.targets] (at most [count]). [KeywordExpansions.expand] writes it out. */
    @Serializable @SerialName("support") data class Support(val count: Value, val slot: String) : KeywordAction
    @Serializable @SerialName("detain") data class Detain(val objects: Objects) : KeywordAction
    /** [objects] endure [count] (CR 701.63a): each one's controller creates a [count]/[count] white Spirit creature token unless they put
     * [count] +1/+1 counters on it; enduring 0 does nothing (701.63b). tdm: "Anafenza endures 2", "it endures X" (the creature that
     * entered). */
    @Serializable @SerialName("endure") data class Endure(val objects: Objects, val count: Value) : KeywordAction
    /** "Exile three cards from your graveyard or sacrifice a Food" (CR 701.61a). */
    @Serializable @SerialName("forage") data object Forage : KeywordAction
    /** Exile this card from its owner's hand face down; it becomes foretold: what the foretell special action does once its {2} is paid (CR 702.143a, b). */
    @Serializable @SerialName("foretell") data object Foretell : KeywordAction
    /** Cloak (CR 701.58a): put cards onto the battlefield face down under the cloaking player's control as 2/2 creatures with ward {2}
     * ([ObjectMark.Cloaked]), one at a time (701.58e): the top [count] cards of their library, or, given [cards], those cards wherever
     * they are ("cloak a card from your hand", "cloak the top card of that player's library", "cloak two of them"; [count] is then
     * unused). The bind of [Effect.Action] names the cloaked permanents. */
    @Serializable @SerialName("cloak") data class Cloak(val count: Value, val cards: Objects? = null) : KeywordAction
    @Serializable @SerialName("time-travel") data object TimeTravel : KeywordAction
    @Serializable @SerialName("ring-tempts") data object TheRingTemptsYou : KeywordAction
    /** Exert [objects]: they don't untap during their controller's next untap step (CR 701.43). */
    @Serializable @SerialName("exert") data class Exert(val objects: Objects) : KeywordAction
    /** khm chunk 04: unattach [objects] as a cost ("Unattach Toralf's Hammer: ..."), CR 701.3d; it can be paid only while it is attached to something. */
    @Serializable @SerialName("unattach") data class Unattach(val objects: Objects) : KeywordAction
    /** Behold [count] [filter]s: reveal them from your hand and/or choose them among permanents you control, each a different
     * object (CR 701.4a; ecl: "Behold three Elementals"). */
    @Serializable @SerialName("behold") data class Behold(val filter: ObjectFilter, val count: Value) : KeywordAction
    /** Exile cards from your graveyard with total mana value [amount] or more (CR 701.59a). */
    @Serializable @SerialName("collect-evidence") data class CollectEvidence(val amount: Value) : KeywordAction
    /** "Earthbend N": target land you control becomes … (CR 701.66a). Keyword actions that target name a [slot]
     * declared in the enclosing [Instructions.targets], one per use. */
    @Serializable @SerialName("earthbend") data class Earthbend(val amount: Value, val slot: String) : KeywordAction
    /** "The next time [objects] would be destroyed this turn, instead remove all damage marked on it and its controller
     * taps it. If it's an attacking or blocking creature, remove it from combat" (CR 701.19a): a one-use shield effect
     * object. */
    @Serializable @SerialName("regenerate") data class Regenerate(val objects: Objects) : KeywordAction
    // fra
    /** "Empower Jace N" (CR 701.71a): if you don't control a Jace planeswalker token, create a blue Jace planeswalker token
     * with 0 loyalty, "[−1]: Surveil 1" and "[−3]: Draw a card"; then choose a Jace planeswalker token you control and put
     * [count] loyalty counters on it. [KeywordExpansions.expand] writes it out. */
    @Serializable @SerialName("empower-jace") data class EmpowerJace(val count: Value) : KeywordAction
    // hob
    /** "Recruit" (CR 701.70a): draw a card, then discard a card; if a nonland card was discarded this way, create a 1/1 white
     * Human Soldier creature token. [KeywordExpansions.expand] writes it out. */
    @Serializable @SerialName("recruit") data object Recruit : KeywordAction
    // tla
    /** "Airbend [objects]" (CR 701.65a): exile those permanents and/or spells; for each card exiled this way, for as long as it
     * remains exiled, its owner may cast it by paying {2} rather than paying its mana cost. The bind of [Effect.Action] names the
     * exiled cards. Triggers "whenever you airbend" once for the instruction (701.65b). */
    @Serializable @SerialName("airbend") data class Airbend(val objects: Objects) : KeywordAction
    // fin
    /** "Meld them into [into]" (CR 701.42a): the two cards of [objects], a meld pair, are put onto the battlefield with their back faces up and
     * combined as one permanent (CR 713.1): [into], the back face both cards share. If they can't be melded, they stay where they are (701.42c). */
    @Serializable @SerialName("meld") data class Meld(
        val objects: Objects, val into: String,
        // bro
        /** The melded permanent enters tapped ("It enters tapped and attacking."). */
        val tapped: Boolean = false,
        /** It enters attacking (CR 508.4: not declared as an attacker, so "whenever attacks" doesn't trigger); null = not attacking. */
        val attacking: AttackTarget? = null,
    ) : KeywordAction
    // ecl
    /** "[Players] blight(s) N" (CR 701.68a): each of [players] puts [count] -1/-1 counters on a creature they control. A player who
     * can't do it (no creatures) can't choose to blight (701.68b); the bind of [Effect.Action] or [CostPart.Action] names the creature
     * chosen, "the blighted creature" (701.68c). As a cost, [players] is the payer. */
    @Serializable @SerialName("blight") data class Blight(val players: Players, val count: Value) : KeywordAction
}
