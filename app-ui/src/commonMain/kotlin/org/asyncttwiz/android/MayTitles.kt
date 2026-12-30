package org.asyncttwiz.android

import arcanum.api.CostPart
import arcanum.api.KeywordKind
import arcanum.engine.decision.Decision
import org.asyncttwiz.protocol.Faults

/**
 * STK-285 (owner, 2026-12-25): the title of a yes or no ([Decision.May]), saying in a few words what is asked, the card's whole sentence
 * being the line under it: the ability's keyword when it has one ("Miracle", "Kicker", "Unleash"), else a short question built from the
 * verb after "may" ("Cast it?", "Pay {2}?", "Put onto the battlefield?"). A verb no form is written for is a fault, titled by the verb.
 */
object MayTitles {
    /** The title of [d]; [keyword]: the keyword whose ability asks it, when a host knows of one. */
    fun of(d: Decision.May, keyword: String? = null): String {
        keyword?.takeIf { it.isNotBlank() }?.let { return it }
        val text = d.text.trim()
        // The engine's own questions of a keyword: an optional cost's and splice's of a cast, miracle's reveal (CR 702.94a: the only one that
        // asks of the drawn card itself)
        PAY_KEYWORD.matchEntire(text)?.let { m -> m.groupValues[1].takeIf { it != "optional" }?.let { return it } }
        if (SPLICE.matches(text)) return "Splice"
        // The question of a card with several miracles names the one it is about, with its cost
        if (text.startsWith(MIRACLE)) return text.removePrefix(MIRACLE).trim().removeSurrounding("(", ")").ifEmpty { "Miracle" }
        val asked = text.replace(APPLY, "").removeSuffix("?").trim()
        if (asked.length <= KEYWORD_LENGTH) keywordOf(asked)?.let { return asked }
        // "Counter target spell unless its controller pays {2}.": only the paying is theirs to choose
        val unless = UNLESS.find(asked)
        val may = MAY.find(asked)?.takeIf { unless == null || it.range.first < unless.range.first }
        // "Its controller may search their library": asked of that player, whose own library it is
        val own = may != null && OTHERS.containsMatchIn(asked.substring(0, may.range.first))
        val words = if (may != null) asked.substring(may.range.last + 1)
            else if (unless != null) "pay ${asked.substring(unless.range.last + 1)}"
            else if (PAY_KEYWORD.matches(text)) "" else asked.replace(FOR_EACH, "")
        return short(words.trimStart(' ', ':').let { if (own) it.replace(THEIR_OWN, "your") else it }, d) ?: d.cost?.let { costTitle(it, d) } ?: fault(words, d)
    }

    /** The question [words] ("sacrifice another creature. If you do, …", from the verb on) come to; null when no form fits them. */
    private fun short(words: String, d: Decision.May): String? {
        val sentence = words.substringBefore(". ").substringBefore('\n').trimEnd('.', '?')
        val verb = sentence.takeWhile { it.isLetter() || it == '\'' }.lowercase()
        val rest = sentence.drop(verb.length).trim()
        // The verb's own object: up to the next clause
        val what = rest.split(CLAUSE, limit = 2).first().trim()
        fun has(vararg any: String) = any.any { it in rest }
        val title = verb.replaceFirstChar { it.uppercase() }
        return when (verb) {
            "" -> null
            "pay" -> payTitle(what, d)
            "cast" -> pointed(what)?.let { "Cast $it?" } ?: "Cast a spell?"
            "play" -> pointed(what)?.let { "Play $it?" } ?: if ("land" in what) "Play a land?" else "Play a card?"
            "put" -> putTitle(rest)
            "have" -> haveTitle(rest)
            "search" -> when {
                rest.startsWith("your") -> if (rest.startsWith("your graveyard") && !has("library")) "Search your graveyard?" else "Search your library?"
                else -> "Search their library?"
            }
            "discard" -> if (rest.startsWith("your hand") || rest.startsWith("all the cards in your hand")) "Discard your hand?" else title(title, what)
            "draw" -> "Draw?"
            "choose" -> when {
                rest.startsWith("not to untap") -> "Leave it tapped?"
                rest.startsWith("a new target") -> "Choose a new target?"
                has("new target") -> "Choose new targets?"
                what.length <= 16 -> "Choose $what?"
                has("card") -> "Choose a card?"
                else -> "Choose one?"
            }
            "tap", "untap" -> rest.removePrefix("or untap ").let { of -> title(if (of != rest) "Tap or untap" else title, of) }
            "look" -> when {
                has("additional") -> "Look at more cards?"
                has("hand") -> "Look at their hand?"
                has("the top card") -> "Look at the top card?"
                has("the top") -> "Look at the top cards?"
                else -> "Look at ${pointed(rest.removePrefix("at ")) ?: "cards"}?"
            }
            "reveal" -> when {
                rest.startsWith("your hand") -> "Reveal your hand?"
                // "The first card you draw each turn as you draw it": asked of the card being drawn (STK-265)
                rest.startsWith("the first card") -> "Reveal it?"
                else -> title(title, what)
            }
            "create" -> if (ONE.containsMatchIn(rest)) "Create a token?" else "Create tokens?"
            "gain", "lose" -> when {
                rest.startsWith("control") -> "$title control?"
                LIFE.containsMatchIn(what) && what.length <= 8 -> "$title $what?"
                has("life") -> "$title life?"
                else -> title(title, what)
            }
            "exchange" -> if (has("life total")) "Exchange life totals?" else if (has("control")) "Exchange control?" else "Exchange them?"
            "remove", "move" -> when {
                has("counters") -> "$title counters?"
                has("counter") -> "$title a counter?"
                has("from combat") -> "Remove from combat?"
                verb == "move" -> null
                else -> title(title, what)
            }
            "collect" -> "Collect evidence?"
            // An amount or a cost is part of what is asked
            "blight", "waterbend", "discover", "scry", "surveil" -> if (what.length <= 16) "${"$title $what".trim()}?" else "$title?"
            "turn" -> if (has("face down")) "Turn it face down?" else "Turn it face up?"
            "shuffle" -> if (has("into")) "Shuffle into the library?" else "Shuffle?"
            "promise" -> "Promise a gift?"
            "spend" -> "Spend mana?"
            "begin" -> "Begin with it?"
            "add" -> if (what.startsWith("{") && ' ' !in what) "Add $what?" else "Add mana?"
            "switch" -> "Switch power and toughness?"
            "change" -> if (has("target")) "Change the target?" else null
            "prevent" -> "Prevent damage?"
            "assign" -> "Assign damage?"
            "roll" -> if (has("dice")) "Roll the dice?" else "Roll a die?"
            "flip" -> if (has("coin")) "Flip a coin?" else title(title, what)
            "pair" -> "Pair them?"
            "take" -> if (has("extra turn")) "Take an extra turn?" else null
            "skip" -> if (what.length <= 20) "Skip $what?" else "Skip it?"
            "venture" -> "Venture into the dungeon?"
            "repeat" -> "Repeat it?"
            "do" -> "Do so?"
            in PLAIN -> title(title, what)
            else -> null
        }
    }

    /** "[verb] it?", "[verb] them?" or "[verb] the top card?" for an object the sentence points at, else "[verb]?" (which one is chosen after). */
    private fun title(verb: String, what: String): String = "$verb${pointed(what)?.let { " $it" } ?: ""}?"

    /** How a title names the object [what] begins with: "it" or "them" for one the sentence points at (this one, that card, a target, a card
     * by its name), "the top card" of a library; null for one still to choose ("a creature", "another artifact"). */
    private fun pointed(what: String): String? = when {
        what.startsWith("the top ") -> if (Regex("""^the top card\b""").containsMatchIn(what)) "the top card" else "the top cards"
        THEM.containsMatchIn(what) -> "them"
        IT.containsMatchIn(what) -> "it"
        what.firstOrNull()?.isUpperCase() == true && !what.startsWith("X ") -> "it"
        else -> null
    }

    private fun payTitle(what: String, d: Decision.May): String? {
        val mana = MANA.find(what)?.value
        return when {
            mana != null -> "Pay $mana?"
            "mana cost" in what -> "Pay its mana cost?"
            // An amount worked out from the board, when the question has no cost of its own to show
            what.startsWith("an amount of ") && d.cost == null -> "Pay that much ${what.removePrefix("an amount of ").substringBefore(' ')}?"
            what.startsWith("mana equal") && d.cost == null -> "Pay that much mana?"
            what.isNotEmpty() && what.length <= SHORT_COST && "the cost" !in what -> "Pay $what?"
            "life" in what && d.cost == null -> "Pay life?"
            else -> null
        }
    }

    /** The title of a question to pay [cost] whose words say no short one ("unless its controller pays {2} plus an additional …"). */
    private fun costTitle(cost: arcanum.api.Cost, d: Decision.May): String {
        if (cost.parts.isNotEmpty() && cost.parts.all { it is CostPart.Mana || it is CostPart.PayLife }) return "Pay ${costText(cost)}?"
        val label = cost.parts.singleOrNull()?.let { costText(cost) } ?: return "Pay the cost?"
        return if (label.isBlank()) fault(d.text, d) else "$label?"
    }

    /** "Put onto the battlefield?": where it goes, or the counters put. */
    private fun putTitle(rest: String): String? {
        COUNTER.find(rest)?.let { m -> if ("onto the battlefield" !in rest.substring(0, m.range.first)) return if (m.value == "counters on") "Put counters?" else "Put a counter?" }
        return PLACE.find(rest)?.value?.let { place -> when {
            place.startsWith("on top") || place.startsWith("on the top") -> "Put on top?"
            place.startsWith("on the bottom") -> "Put on the bottom?"
            "library" in place -> "Put into the library?"
            place.startsWith("into") && !place.startsWith("into your") -> "Put into their ${place.substringAfterLast(' ')}?"
            else -> "Put $place?"
        } }
    }

    /** "You may have …": what is done, by whom where a player does it ("Have them draw?"). */
    private fun haveTitle(rest: String): String? {
        val m = HAD.find(rest) ?: return null
        val done = m.value.lowercase()
        val after = rest.substring(m.range.last + 1)
        // "Target opponent may have you create two tokens": "you" is the other player to the one asked
        if ((PLAYER.containsMatchIn(rest.substring(0, m.range.first)) || rest.startsWith("you ")) && done != "exchange") return "Have them $done${when {
            done == "draw" -> ""
            "life" in after -> " life"
            "control of" in after -> " control"
            "tokens" in after -> " tokens"
            "token" in after -> " a token"
            else -> ""
        }}?"
        return when (done) {
            "enter" -> if ("copy of" in after) "Enter as a copy?" else if ("counters" in after) "Enter with counters?" else if ("counter" in after) "Enter with a counter?"
                else if ("tapped" in after) "Enter tapped?" else "Enter?"
            "become" -> if (rest.startsWith("your life total")) "Change your life total?" else if ("base power" in rest.substring(0, m.range.first)) "Change its power?"
                else if ("copy of" in after) "Become a copy?" else if (A_CREATURE.containsMatchIn(after)) "Become a creature?" else if (after.startsWith(" copies of")) "Become copies?"
                else after.split(CLAUSE, limit = 2).first().takeIf { it.isNotBlank() && it.length <= 24 }?.let { "Become$it?" } ?: "Become something else?"
            "deal" -> "Deal damage?"
            "assign" -> "Assign damage?"
            "gain", "lose" -> if ("life" in after) "${done.replaceFirstChar { it.uppercase() }} life?" else after.substringBefore(" until").takeIf { done == "gain" && it.length in 2..20 }?.let { "Gain$it?" } ?: "${done.replaceFirstChar { it.uppercase() }}?"
            "exchange" -> "Exchange life totals?".takeIf { "life" in after } ?: "Exchange them?"
            "get" -> Regex("""^ ([+-]\w+/[+-]\w+)""").find(after)?.let { "Get ${it.groupValues[1]}?" }
            "phase" -> "Phase out?"
            else -> "${done.replaceFirstChar { it.uppercase() }}?"
        }
    }

    /** The keyword [words] are, with its amount or cost ("Unleash", "Dredge 3"). */
    private fun keywordOf(words: String): KeywordKind? = KeywordKind.all.firstOrNull { k ->
        words.startsWith(k.text, ignoreCase = true) && words.drop(k.text.length).let { it.isEmpty() || KEYWORD_AMOUNT.matches(it) } }

    /** Owner's placeholder rule (LOB-090, LOB-241): a question no title is written for is reported; its verb is shown. */
    private fun fault(words: String, d: Decision.May): String {
        val verb = (Regex("[A-Za-z]{2,}").find(words) ?: Regex("[A-Za-z]{2,}").find(d.text))?.value.orEmpty().replaceFirstChar { it.uppercase() }
        return Faults.placeholder("MayTitles", "yes or no without a short title", "$verb?", mapOf("decision" to d.id.value, "text" to d.text))
    }

    private const val MIRACLE = "You may reveal this card as you draw it."
    /** The longest a keyword with its amount is as a title. */
    private const val KEYWORD_LENGTH = 24
    /** The longest a cost's own words are as a title ("any amount of {E}"). */
    private const val SHORT_COST = 22
    private val PAY_KEYWORD = Regex("""Pay the (.+) cost\?""")
    private val SPLICE = Regex("""Splice .+ onto it\?""")
    /** An optional replacement's question ([arcanum.engine] asks "Apply …?", or "Apply to <name>: …"). */
    private val APPLY = Regex("""^Apply (to [^:]+: )?""")
    private val KEYWORD_AMOUNT = Regex("""( (\d+|X)|[ —]*(\{[^}]+\})+)""")
    private val MAY = Regex("""\bmay\b( (instead|also|then|still))?""")
    private val UNLESS = Regex("""\bunless [^.;]*?\b(pays?)\b""")
    private val OTHERS = Regex("""\b(they|player|opponent|controller|owner)\s*$""", RegexOption.IGNORE_CASE)
    private val THEIR_OWN = Regex("""\b(their|his or her)\b""")
    private val FOR_EACH = Regex("""^For each [^,]+, """)
    private val CLAUSE = Regex(""", |; |: | \(| rather than | without | instead of | if | unless | or put """)
    private val MANA = Regex("""^(\{[^}]+\})+(?= |$)""")
    private val ONE = Regex("""^(a|an|one)\b""")
    private val LIFE = Regex("""^(\d+|X) life$""")
    private val IT = Regex("""^(it|itself|this|that|him|her|the|target|another target|enchanted|equipped|up to one target)\b""")
    private val THEM = Regex("""^(them|those|these|both|all|((up to|any number of|two|three|X) )+((two|three|four|other) )?target)\b""")
    private val COUNTER = Regex("""\bcounters? on\b""")
    private val PLACE = Regex("""\b(onto the battlefield|into (your|their|its owner's|that player's|his or her|her|his|exile)( (hand|graveyard|library))?|""" +
        """on (the )?top|on the bottom)\b""")
    private val HAD = Regex("""\b(enter|become|deal|assign|fight|connive|draw|discard|mill|lose|gain|exchange|sacrifice|explore|attack|block|get|phase|""" +
        """untap|tap|shuffle|exile|investigate|create)\b""")
    private val A_CREATURE = Regex("""^ an? [^.]*\bcreature\b""")
    private val PLAYER = Regex("""\b(player|players|opponent|opponents|controller|owner|they)\b""")
    /** Verbs whose title is the verb and the object the sentence points at. */
    private val PLAIN = setOf("sacrifice", "exile", "return", "mill", "copy", "transform", "convert", "attach", "unattach", "destroy", "counter", "exert", "activate",
        "untap", "forage", "behold", "suspect", "plot", "draft", "regenerate", "goad", "double", "fight", "learn", "explore", "investigate", "proliferate", "populate",
        "connive", "manifest", "cloak", "reroll", "detain", "bolster", "adapt", "incubate", "conjure", "attack", "block", "ignore", "unlock", "cycle", "foretell",
        "phase", "crew", "saddle", "equip", "clash", "amass", "support", "fateseal", "airbend", "earthbend", "firebend", "harness", "endure", "station")
}
