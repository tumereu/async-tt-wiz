@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.android

import arcanum.api.CardDefinition
import arcanum.api.Duration
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Move
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ControlSince
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.LoggedChange
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import arcanum.engine.state.setup
import arcanum.engine.view.AbilityOrigin
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HIS-091 (owner 2026-11-21: "very valuable information, not sure if the log is very helpful otherwise"): event texts name
 * what a spell or ability targeted and what an attack attacked, as the viewer may see it (HIS-062), with each seen target
 * in its player's colour in the game log (HIS-240).
 */
class EventTargetTextTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val names = mapOf("alice" to "Alice", "bob" to "Bob")
    private fun id(name: String) = ObjectId.Card(CardId(name), 0)
    private val spark = id("bob.spark")
    private val herald = id("bob.herald")
    private val cub = id("alice.cub")
    private val hidden = id("alice.morph")
    private val inHand = id("alice.hand")
    private val inLibrary = id("alice.library")
    private val inGraveyard = id("alice.graveyard")
    private val sage = id("alice.sage")
    private val siege = id("alice.siege")
    private val bobCub = id("bob.cub")
    private val raider = id("bob.raider")
    private val gone = id("alice.gone")
    private fun card(id: ObjectId.Card, owner: PlayerId, zone: Zone, name: String, time: Long, faceDown: Boolean = false) =
        GameObject(id, owner, owner, zone, CardDefinition(Layout.Normal, listOf(FaceDefinition(name))), timestamp = time, faceDown = faceDown)
    private val goneBefore = card(gone, alice, Zone.Battlefield, "Ash Pup", 20)
    private val goneAfter = card(ObjectId.Card(gone.card, 1), alice, Zone.Graveyard, "Ash Pup", 21)
    private val state = GameState.of(
        players = listOf(PlayerState(alice, 20, hand = listOf(inHand), library = listOf(inLibrary),
            graveyard = listOf(inGraveyard, goneAfter.id)), PlayerState(bob, 20)),
        objects = listOf(card(spark, bob, Zone.Stack, "Storm Spark", 1), card(herald, bob, Zone.Battlefield, "Ember Herald", 2),
            card(cub, alice, Zone.Battlefield, "Ember Cub", 3), card(hidden, alice, Zone.Battlefield, "Ember Lurker", 4, faceDown = true),
            card(inHand, alice, Zone.Hand, "Ember Secret", 5), card(inLibrary, alice, Zone.Library, "Ember Depths", 6),
            card(inGraveyard, alice, Zone.Graveyard, "Ember Bones", 7), card(sage, alice, Zone.Battlefield, "Ember Sage", 8),
            card(siege, alice, Zone.Battlefield, "Ember Siege", 9), card(bobCub, bob, Zone.Battlefield, "Ember Cub", 10),
            card(raider, bob, Zone.Battlefield, "Ember Raider", 11), goneAfter).associateBy { it.id },
        battlefield = listOf(herald, cub, hidden, sage, siege, bobCub, raider), stack = listOf(spark),
        turn = TurnState(3, bob, TurnStep.PrecombatMain), priority = PriorityState(bob),
        // The Ash Pup Bob targeted died since: the engine's record of the turn knows where it was
        log = listOf(LoggedChange(3, Change.ZoneChange(listOf(Move(goneBefore, goneAfter, 0, 0))))))

    private fun item(id: ObjectId, kind: StackItemKind, source: ObjectId, vararg targets: TargetRef, origin: AbilityOrigin? = null) =
        StackItem(id, kind, bob, source, null, origin, targets = mapOf("target" to targets.toList()), timestamp = 30)
    private fun cast(vararg targets: TargetRef) = GameEvent("e", "p", "bob", EnginePart(0, listOf(
        EngineStep(Input.Cast(bob, ObjectId.Card(spark.card, 0)), listOf(Change.StackItemAdded(item(spark, StackItemKind.Spell, spark, *targets), null))))))
    private fun text(event: GameEvent, viewer: String) = EngineEventText.of(event, state, viewer, names, Departed.NONE)
    private fun pieces(event: GameEvent, viewer: String) =
        EngineEventText.pieces(text(event, viewer), EngineEventText.marks(event, state, viewer, names, Departed.NONE))
    private fun card(of: ObjectId) = TargetRef.Object(of)

    // HIS-240, CR 112.2: a copy of Bob's Storm Spark Alice gained control of: as it resolves or is countered its name is in her colour, one still his in his
    @Test fun aStolenCopyIsInItsControllersColour() {
        val copy = StackItem(ObjectId.StackItem("copy:31"), StackItemKind.SpellCopy(spark), bob, spark, null, timestamp = 31, copyOf = spark)
        val stolen = arcanum.engine.state.ObjectSnapshot(copy.id, bob, alice, Zone.Stack, null)
        listOf(arcanum.engine.change.Meaning.Resolved, arcanum.engine.change.Meaning.Countered).forEach { how ->
            fun marks(seen: arcanum.engine.state.ObjectSnapshot?) = EngineEventText.marks(GameEvent("e", "p", "bob", EnginePart(0, listOf(
                EngineStep(Input.PassPriority(bob), listOf(Change.StackItemRemoved(copy, 1, listOf(how), seen = seen)))))), state, "bob", names, Departed.NONE)
            assertTrue(EventTextMark("Storm Spark", "alice") in marks(stolen) && EventTextMark("Storm Spark", "bob") !in marks(stolen), "${marks(stolen)}")
            assertTrue(EventTextMark("Storm Spark", "bob") in marks(null), "${marks(null)}")
        }
    }

    // HIS-091, HIS-062, TBL-256 (CR 731.2a, e): a creature merged on top of another is named by the card it shows; the card face down under it isn't named to
    // anyone here
    @Test fun aMergedTargetIsNamedByTheCardItShows() {
        val whole = state.deepCopy()
        val lurker = whole.obj(hidden)!!
        whole.setup.objects[hidden] = lurker.copy(faceDown = false, statuses = listOf(arcanum.engine.state.ObjectStatus.Merged(ownFaceDown = true,
            above = listOf(arcanum.engine.state.MergedPart(id("alice.drake"), alice, CardDefinition(Layout.Normal, listOf(FaceDefinition("Ember Drake"))))))))
        val event = cast(card(hidden))
        for (viewer in listOf("alice", "bob")) {
            val said = EngineEventText.of(event, whole, viewer, names, Departed.NONE)
            assertTrue("Ember Drake" in said && "Ember Lurker" !in said, said)
        }
    }

    // HIS-244, HIS-062 (problem report CEAT8F: an old cast read "targeting a card" with a "target that is nowhere" fault): a target
    // older than the turns the engine keeps (no object, no last known information) reads as it left in a later loaded event:
    // Bob's token where it was, by its name; Bob's card in his hand hidden from Alice, named to Bob; no fault
    @Test fun aTargetGoneLongAgoReadsAsItLeftInALaterEvent() {
        val token = id("bob.token")
        val secret = id("bob.secret")
        val tokenThere = GameObject(token, bob, bob, Zone.Battlefield, CardDefinition(Layout.Normal, listOf(FaceDefinition("Elemental Token"))),
            token = true, timestamp = 40)
        val tokenDead = tokenThere.copy(id = ObjectId.Card(token.card, 1), zone = Zone.Graveyard)
        val secretInHand = card(secret, bob, Zone.Hand, "Ember Secret", 41)
        val later = GameEvent("later", "p", "alice", EnginePart(0, listOf(EngineStep(null, listOf(
            Change.ZoneChange(listOf(Move(tokenThere, tokenDead, 0, 0))), Change.Removed(listOf(arcanum.engine.change.Placed(tokenDead, 0))),
            Change.ZoneChange(listOf(Move(secretInHand, secretInHand.copy(id = ObjectId.Card(secret.card, 1), zone = Zone.Graveyard), 0, 0))))))))
        // Turn 5: the engine forgot turn 2's moves
        val forgotten = GameState.of(players = listOf(PlayerState(alice, 20), PlayerState(bob, 20)), turn = TurnState(5, alice, TurnStep.PrecombatMain))
        val departed = Departed.of(listOf(later))
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            // (the spell's card is gone from this bare board too: "a card")
            assertEquals("Bob cast a card targeting Bob's Elemental Token", EngineEventText.of(cast(TargetRef.Object(token)), forgotten, "alice", names, departed))
            assertEquals("Bob cast a card targeting a card in Bob's hand", EngineEventText.of(cast(TargetRef.Object(secret)), forgotten, "alice", names, departed))
            assertTrue(EngineEventText.of(cast(TargetRef.Object(secret)), forgotten, "bob", names, departed).endsWith("targeting Ember Secret in your hand"))
            assertEquals(emptyList(), faults.map { it.key })
            // Without the loaded events it is the reported stand-in
            assertTrue(EngineEventText.of(cast(TargetRef.Object(token)), forgotten, "alice", names, Departed.NONE).endsWith("targeting a card"))
            assertEquals(listOf("EngineEventText: target that is nowhere"), faults.map { it.key }.distinct())
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // HIS-244 (fault PHKN2U: "Stack target without a name"): Bob's activation copying a trigger of his targeted that trigger;
    // two turns later the engine has forgotten the trigger (no Stack item, no recorded event), and the trigger's source has
    // left too: the text names the trigger by its source as it was in the loaded events, no fault
    @Test fun anAbilityTargetingATriggerGoneLongAgoNamesIt() {
        val warden = id("bob.warden")
        val wardenThere = card(warden, bob, Zone.Battlefield, "Ember Warden", 50)
        val trigger = StackItem(ObjectId.StackItem("stack:trigger:184"), StackItemKind.Triggered, bob, warden, null,
            AbilityOrigin.Printed(0, 0), timestamp = 51)
        val copier = StackItem(ObjectId.StackItem("stack:activated:185"), StackItemKind.Activated, bob, herald, null,
            AbilityOrigin.Printed(0, 0), targets = mapOf("target" to listOf(TargetRef.Object(trigger.id))), timestamp = 52)
        val triggered = GameEvent("trig", "p", "bob", EnginePart(0, listOf(EngineStep(null, listOf(Change.StackItemAdded(trigger, 0))))))
        val activated = GameEvent("act", "p", "bob", EnginePart(0, listOf(
            EngineStep(Input.Activate(bob, herald, AbilityOrigin.Printed(0, 0)), listOf(Change.StackItemAdded(copier, 0))))))
        val later = GameEvent("later", "p", "bob", EnginePart(0, listOf(EngineStep(null, listOf(
            Change.StackItemRemoved(copier, 0), Change.StackItemRemoved(trigger, 0),
            Change.ZoneChange(listOf(Move(wardenThere, wardenThere.copy(id = ObjectId.Card(warden.card, 1), zone = Zone.Exile), 0, 0))))))))
        // Turn 5: the engine forgot turn 3's Stack; the warden's card has left the board this test keeps
        val forgotten = GameState.of(players = listOf(PlayerState(alice, 20), PlayerState(bob, 20)),
            objects = state.objects.filterKeys { it == herald }, battlefield = listOf(herald), turn = TurnState(5, alice, TurnStep.PrecombatMain))
        val departed = Departed.of(listOf(triggered, activated, later))
        val faults = mutableListOf<org.asyncttwiz.protocol.Fault>()
        val sink = org.asyncttwiz.protocol.Faults.sink
        org.asyncttwiz.protocol.Faults.sink = { faults += it }
        try {
            assertEquals("Bob activated Ember Herald's ability targeting Ember Warden's ability",
                EngineEventText.of(activated, forgotten, "alice", names, departed))
            assertEquals(emptyList(), faults.map { it.key })
            // Without the loaded events it is the reported stand-in
            assertTrue(EngineEventText.of(activated, forgotten, "alice", names, Departed.NONE).endsWith("targeting a spell or ability"))
            assertEquals(listOf("EngineEventText: Stack target without a name"), faults.map { it.key }.distinct())
        } finally { org.asyncttwiz.protocol.Faults.sink = sink }
    }

    // HIS-243, HIS-244, HIS-240: a creature target by whose it is, for both players, in its controller's colour
    @Test fun aSpellNamesItsTarget() {
        assertEquals("Bob cast Storm Spark targeting your Ember Cub", text(cast(card(cub)), "alice"))
        assertEquals("You cast Storm Spark targeting Alice's Ember Cub", text(cast(card(cub)), "bob"))
        assertEquals(listOf("Bob" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting " to null, "your Ember Cub" to "alice"),
            pieces(cast(card(cub)), "alice"))
        // Two Ember Cubs: each in its own controller's colour
        assertEquals(listOf("You" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting " to null, "Alice's Ember Cub" to "alice",
            " and " to null, "your Ember Cub" to "bob"), pieces(cast(card(cub), card(bobCub)), "bob"))
    }

    // HIS-243, HIS-240: a player as "you" or by name, in their colour; the caster's own self as "yourself"
    @Test fun aPlayerTarget() {
        assertEquals("Bob cast Storm Spark targeting you", text(cast(TargetRef.Player(alice)), "alice"))
        assertEquals("You cast Storm Spark targeting Alice", text(cast(TargetRef.Player(alice)), "bob"))
        assertEquals("You cast Storm Spark targeting yourself", text(cast(TargetRef.Player(bob)), "bob"))
        assertEquals("Bob cast Storm Spark targeting Bob", text(cast(TargetRef.Player(bob)), "alice"))
        assertEquals(listOf("Bob" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting " to null, "you" to "alice"),
            pieces(cast(TargetRef.Player(alice)), "alice"))
        assertEquals(listOf("You" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting " to null, "yourself" to "bob"),
            pieces(cast(TargetRef.Player(bob)), "bob"))
    }

    // HIS-243: several targets as a list; past three, "and N more"; one target chosen twice once
    @Test fun severalTargets() {
        assertEquals("Bob cast Storm Spark targeting you and your Ember Cub", text(cast(TargetRef.Player(alice), card(cub)), "alice"))
        assertEquals("Bob cast Storm Spark targeting you, your Ember Cub and your Ember Sage",
            text(cast(TargetRef.Player(alice), card(cub), card(sage)), "alice"))
        assertEquals("Bob cast Storm Spark targeting you, your Ember Cub, your Ember Sage and 2 more",
            text(cast(TargetRef.Player(alice), card(cub), card(sage), card(siege), card(herald)), "alice"))
        assertEquals("Bob cast Storm Spark targeting your Ember Cub", text(cast(card(cub), card(cub)), "alice"))
    }

    // HIS-243: an ability names its targets after what was activated
    @Test fun anAbilityNamesItsTarget() {
        val ability = StackItem(ObjectId.StackItem("a1"), StackItemKind.Activated, bob, herald, null, AbilityOrigin.Printed(0, 0),
            targets = mapOf("target" to listOf(TargetRef.Player(alice))), timestamp = 31)
        val event = GameEvent("e", "p", "bob", EnginePart(0, listOf(
            EngineStep(Input.Activate(bob, herald, AbilityOrigin.Printed(0, 0)), listOf(Change.StackItemAdded(ability, 0))))))
        assertEquals("Bob activated Ember Herald's ability targeting you", text(event, "alice"))
        assertEquals("You activated Ember Herald's ability targeting Alice", text(event, "bob"))
        // A spell targeting that ability on the Stack names it by its source, in its controller's colour
        val onStack = GameState.of(players = state.players, objects = state.objects, battlefield = state.battlefield,
            stack = listOf(spark, ability.id), stackItems = mapOf(ability.id to ability), turn = state.turn)
        assertEquals("You cast Storm Spark targeting Ember Herald's ability",
            EngineEventText.of(cast(card(ability.id)), onStack, "bob", names, Departed.NONE))
    }

    // HIS-245, HIS-091 (owner 2026-11-21): what was attacked: a player, a planeswalker, a battle, with how many each
    @Test fun anAttackNamesWhatItAttacked() {
        fun attack(vararg attacks: Attack) = GameEvent("e", "p", "bob", EnginePart(0, listOf(
            EngineStep(Input.DeclareAttackers(bob, attacks.toList()), emptyList()))))
        val atAlice = attack(Attack(herald, TargetRef.Player(alice)), Attack(raider, TargetRef.Player(alice)))
        assertEquals("Bob attacked you with 2", text(atAlice, "alice"))
        assertEquals("You attacked Alice with 2", text(atAlice, "bob"))
        val spread = attack(Attack(herald, TargetRef.Player(alice)), Attack(raider, card(sage)), Attack(bobCub, card(siege)))
        assertEquals("Bob attacked you with 1, your Ember Sage with 1 and your Ember Siege with 1", text(spread, "alice"))
        assertEquals("You attacked Alice with 1, Alice's Ember Sage with 1 and Alice's Ember Siege with 1", text(spread, "bob"))
        assertEquals(listOf("Bob" to "bob", " attacked " to null, "you" to "alice", " with 1, " to null, "your Ember Sage" to "alice",
            " with 1 and " to null, "your Ember Siege" to "alice", " with 1" to null), pieces(spread, "alice"))
        assertEquals("Bob: no attack", text(attack(), "alice"))
    }

    // HIS-244, HIS-062: a hidden target reads only as the viewer may see it, with no name to colour; its owner reads its name
    @Test fun hiddenTargetsAreNeverNamed() {
        assertEquals("You cast Storm Spark targeting Alice's face-down creature", text(cast(card(hidden)), "bob"))
        assertEquals("Bob cast Storm Spark targeting your face-down Ember Lurker", text(cast(card(hidden)), "alice"))
        assertEquals("You cast Storm Spark targeting a card in Alice's hand", text(cast(card(inHand)), "bob"))
        assertEquals("Bob cast Storm Spark targeting Ember Secret in your hand", text(cast(card(inHand)), "alice"))
        assertEquals("You cast Storm Spark targeting a card in Alice's library", text(cast(card(inLibrary)), "bob"))
        assertEquals("Bob cast Storm Spark targeting a card in your library", text(cast(card(inLibrary)), "alice"))
        for (target in listOf(hidden, inHand, inLibrary)) {
            val marks = EngineEventText.marks(cast(card(target)), state, "bob", names, Departed.NONE)
            assertTrue(marks.none { "Ember Lurker" in it.text || "Ember Secret" in it.text || "Ember Depths" in it.text }, "$marks")
            assertTrue(pieces(cast(card(target)), "bob").none { (text, _) -> "Ember" in text }, "${pieces(cast(card(target)), "bob")}")
        }
        assertEquals(listOf("You" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting a card in " to null, "Alice" to "alice",
            "'s hand" to null), pieces(cast(card(inHand)), "bob"))
    }

    // HIS-244: a public card off the battlefield by where it is; a target that left since reads as it was when targeted
    @Test fun whereTheTargetWas() {
        assertEquals("You cast Storm Spark targeting Ember Bones in Alice's graveyard", text(cast(card(inGraveyard)), "bob"))
        assertEquals(listOf("You" to "bob", " cast " to null, "Storm Spark" to "bob", " targeting " to null,
            "Ember Bones in Alice's graveyard" to "alice"), pieces(cast(card(inGraveyard)), "bob"))
        assertEquals("You cast Storm Spark targeting Alice's Ash Pup", text(cast(card(gone)), "bob"))
        assertEquals("Bob cast Storm Spark targeting your Ash Pup", text(cast(card(gone)), "alice"))
    }

    /** Bob's Storm Spark cast at [target] in the event [id], with what else happened in it. */
    private fun castIn(id: String, target: ObjectId, vararg more: Change) = GameEvent(id, "p", "bob", EnginePart(0, listOf(EngineStep(Input.Cast(bob, spark),
        listOf(Change.StackItemAdded(item(spark, StackItemKind.Spell, spark, card(target)), null)) + more))))

    // HIS-244, HIS-240, CR 613.1b (push review 2026-12-24): a creature Alice gained control of was Bob's up to the event that took it, and is hers
    // in the events after it, whenever the text is made
    @Test fun aCreatureTakenOverIsItsControllersAtEachEvent() {
        val hers = state.objects.getValue(bobCub).copy(controlSince = ControlSince(alice, 3))
        val now = GameState.of(players = state.players, objects = state.objects + (bobCub to hers), battlefield = state.battlefield,
            stack = state.stack, turn = state.turn)
        val before = castIn("before", bobCub)
        val taking = castIn("taking", bobCub, Change.ControlStart(bobCub, ControlSince(bob, 1), ControlSince(alice, 3)))
        val after = castIn("after", bobCub)
        val departed = Departed.of(listOf(before, taking, after))
        fun read(event: GameEvent, viewer: String) = EngineEventText.of(event, now, viewer, names, departed)
        assertEquals("Bob cast Storm Spark targeting Bob's Ember Cub", read(before, "alice"))
        assertEquals("Bob cast Storm Spark targeting Bob's Ember Cub", read(taking, "alice"), "his when it was targeted")
        assertEquals("Bob cast Storm Spark targeting your Ember Cub", read(after, "alice"))
        assertEquals("You cast Storm Spark targeting Alice's Ember Cub", read(after, "bob"))
        assertTrue(EventTextMark("your Ember Cub", "alice") in EngineEventText.marks(after, now, "alice", names, departed), "in her colour")
    }

    // HIS-244, CR 112.2 (push review 2026-12-24): so is a spell on the Stack: hers to whoever targets it once she controls it
    @Test fun aSpellTakenOverIsItsControllersAtEachEvent() {
        val tithe = id("bob.tithe")
        val spell = item(tithe, StackItemKind.Spell, tithe)
        val effect = EffectObject(EffectId("taken"), listOf(Mechanic.ControlledBy(Players.You)), affects = null, locked = listOf(tithe), source = null,
            controller = alice, timestamp = 60, createdTurn = 3, duration = Duration.Indefinitely)
        val now = GameState.of(players = state.players, objects = state.objects + (tithe to card(tithe, bob, Zone.Stack, "Lent Tithe", 32)),
            battlefield = state.battlefield, stack = listOf(tithe, spark), stackItems = mapOf(tithe to spell), effects = mapOf(effect.id to effect), turn = state.turn)
        val cast = GameEvent("cast", "p", "bob", EnginePart(0, listOf(EngineStep(Input.Cast(bob, tithe), listOf(Change.StackItemAdded(spell, null))))))
        val taking = castIn("taking", tithe, Change.EffectAdded(effect))
        val after = castIn("after", tithe)
        val departed = Departed.of(listOf(cast, taking, after))
        assertEquals("Bob cast Storm Spark targeting Bob's Lent Tithe", EngineEventText.of(taking, now, "alice", names, departed), "his when it was targeted")
        assertEquals("Bob cast Storm Spark targeting your Lent Tithe", EngineEventText.of(after, now, "alice", names, departed))
        assertEquals("You cast Storm Spark targeting Alice's Lent Tithe", EngineEventText.of(after, now, "bob", names, departed))
    }
}
