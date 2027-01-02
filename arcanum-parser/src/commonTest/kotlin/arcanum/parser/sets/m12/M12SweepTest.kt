package arcanum.parser.sets.m12

import arcanum.api.Ability
import arcanum.api.Players
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Who "that player" (or "they") of a trigger is when its event names a player only as the controller of one of its objects: that controller as the event
 * happened (CR 603.2, 702.21a), read as [Players.EventController]; where the event is about a player of its own, [Players.EventPlayer]; the attacking
 * player of a combat event is the active player (506.2).
 */
class M12SweepTest {
    private fun read(text: String, type: String = "Enchantment"): String {
        val abilities = OracleParser.parse(OracleCard("Sweep Testing Vigil", "{2}", type, text)).abilities
        assertTrue(abilities.none { it is Ability.Unparsed }, text)
        return abilities.toString()
    }

    private fun namesIn(text: String, type: String = "Enchantment"): Set<String> {
        val read = read(text, type)
        return listOf("EventPlayer", "EventController", "Active", "ControllerOf").filter { Regex("""=$it\b""").containsMatchIn(read) }.toSet()
    }

    // CR 603.2, 702.21a: the event's own player is another player or none
    @Test
    fun theControllerOfAnObjectOfTheEvent() = listOf(
        "Whenever a permanent you control becomes the target of a spell or ability an opponent controls, this enchantment deals 3 damage to that player.",
        "Whenever a permanent you control becomes the target of a spell an opponent controls, if that player controls two or more creatures, draw a card.",
        "Whenever a source an opponent controls deals damage to you, that player loses 1 life.",
        "When a spell or ability an opponent controls causes you to discard this card, that player loses 2 life.",
        "Whenever a creature an opponent controls becomes untapped, that player loses 1 life.",
        "Whenever a creature an opponent controls transforms, that player loses 1 life.",
        "Whenever a creature an opponent controls is turned face up, that player loses 1 life.",
        "Whenever a creature an opponent controls is dealt damage, that player loses 1 life.",
        "Whenever a creature an opponent controls blocks, that player loses 1 life.",
        "Whenever a creature an opponent controls becomes the target of a spell you control, that player loses 1 life.",
        "Whenever a spell or ability an opponent controls counters a spell you control, that player loses 1 life.",
    ).forEach { assertEquals(setOf("EventController"), namesIn(it), it) }

    // CR 603.2: the event is about that player
    @Test
    fun theEventsOwnPlayer() = listOf(
        "Whenever a creature an opponent controls enters, that player loses 1 life.",
        "Whenever a creature an opponent controls dies, that player loses 1 life.",
        "Whenever a creature an opponent controls leaves the battlefield, that player loses 1 life.",
        "Whenever a creature an opponent controls becomes tapped, that player loses 1 life.",
        "Whenever an opponent sacrifices a creature, that player loses 1 life.",
        "Whenever an opponent casts an instant or sorcery spell, they may pay {2}. If they don't, you draw a card.",
        "Whenever a creature an opponent controls enters, they may pay {1}. If they don't, you draw a card.",
    ).forEach { assertEquals(setOf("EventPlayer"), namesIn(it), it) }

    // CR 506.2, 508.1a, 509.1: the attacking player, not the defending player the event is about
    @Test
    fun theAttackingPlayer() = listOf(
        "Whenever a creature an opponent controls attacks, that player loses 1 life.",
        "Whenever a creature an opponent controls becomes blocked, that player loses 1 life.",
        "Whenever a creature an opponent controls attacks and isn't blocked, that player loses 1 life.",
    ).forEach { assertEquals(setOf("Active"), namesIn(it), it) }

    // CR 603.7c: a delayed trigger at a step names the player of the trigger that created it, not the player whose step it is
    @Test
    fun theDelayedTriggersPlayer() {
        listOf(
            "Whenever a creature an opponent controls enters, at the beginning of the next end step, that player loses 1 life.",
            "Whenever a creature an opponent controls dies, that player loses 1 life at the beginning of the next end step.",
        ).forEach {
            val read = read(it)
            assertTrue("ForEach(each=Players(players=EventPlayer), bind=event player" in read && "players=Bound(name=event player)" in read, read)
        }
    }

    // CR 608.2c, 608.2h: the player who controlled the target before the spell gave you control of it
    @Test
    fun theTargetsControllerBeforeTheControlChange() {
        val read = read("Gain control of target creature an opponent controls. Destroy all other creatures that player controls.", "Sorcery")
        assertTrue("ForEach(each=Players(players=ControllerOf(objects=Target(slot=creature))), bind=target's player" in read, read)
        assertTrue("ControlledBy(players=Is(players=Bound(name=target's player)))" in read, read)
    }
}
