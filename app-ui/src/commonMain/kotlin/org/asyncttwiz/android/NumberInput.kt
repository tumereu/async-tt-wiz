package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The most digits a number's area holds at one width (STK-023, STK-030: owner gallery review, 2026-11-06). */
private const val FIXED_DIGITS = 4

/**
 * STK-139, STK-176: what is being written in the numeric inputs of one choice ([Stepper]), by number (its key in the choice), nothing
 * for one whose input is closed. The choice keeps it, not the input: its OK (in the cast panel, Cast) answers with the numbers as
 * written, and the panel's eye brings an input back with what was written in it.
 */
@Stable
class NumberTexts(texts: Map<String, String> = emptyMap()) {
    private var texts by mutableStateOf(texts)
    operator fun get(key: String): String? = texts[key]
    operator fun set(key: String, text: String?) { texts = if (text == null) texts - key else texts + (key to text) }

    /** Why what is written for [key] can't be taken ([numberProblem]); null when it can, or its input is closed. */
    fun problem(key: String, min: Int, max: Int?): String? = texts[key]?.let { numberProblem(it, min, max) }

    /** The number of [key] now: the one written when it can be taken, else [value]. */
    fun number(key: String, value: Int, min: Int, max: Int?): Int =
        texts[key]?.takeIf { numberProblem(it, min, max) == null }?.trim()?.toInt() ?: value

    companion object {
        val Saver = listSaver<NumberTexts, String>({ it.texts.flatMap { (key, text) -> listOf(key, text) } },
            { NumberTexts(it.chunked(2).associate { (key, text) -> key to text }) })
    }
}

/** The [NumberTexts] of the choice [of], kept while its panel is hidden with the eye. */
@Composable
fun rememberNumberTexts(of: String): NumberTexts =
    rememberSaveable(of, key = "numbers written/$of", saver = NumberTexts.Saver) { NumberTexts() }

/**
 * − value + of a choice (an X, "choose a number", a share of a division; I-D48: icon buttons, which say "One less" / "One
 * more" on hold), STK-023, STK-030 (owner gallery review, 2026-11-06): the value's area keeps one width for up to 4 digits,
 * so − and + never move; a tap on it opens the numeric input in its place ([NumberEntry]) to write any value from [min] to
 * [max] (null: no most). [set] takes the new value. What is written meanwhile is in [texts] under [key]; [writing] hears the number
 * it makes ([NumberTexts.number]) whenever that becomes another one. − and + pass the values that [skips] says can't be taken (STK-138).
 */
@Composable
fun Stepper(value: Int, min: Int, max: Int?, texts: NumberTexts = remember { NumberTexts() }, key: String = "", writing: (Int) -> Unit = {},
    skips: (Int) -> Boolean = { false }, set: (Int) -> Unit) {
    val written = texts[key]
    if (written != null) {
        fun write(text: String?) {
            val before = texts.number(key, value, min, max)
            texts[key] = text
            texts.number(key, value, min, max).let { if (it != before) writing(it) }
        }
        NumberEntry(value, written, min, max, ::write, cancel = { write(null) }) { texts[key] = null; set(it) }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val ring = Modifier.size(36.dp).border(1.dp, AutomatumViolet.copy(alpha = .5f), CircleShape)
        val less = (value - 1 downTo min).firstOrNull { !skips(it) }
        TipIconButton(Icons.Outlined.Remove, if (less == null || less == value - 1) "One less" else "Down to $less", ring, enabled = less != null) { less?.let(set) }
        val digits = value.toString().length
        Box(Modifier.padding(horizontal = 6.dp).widthIn(min = 56.dp).height(36.dp)
            .background(Color(0xfff6f3fb), RoundedCornerShape(8.dp))
            .border(1.dp, AutomatumViolet.copy(alpha = .35f), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = "Type a number") { texts[key] = value.toString() }
            .semantics { contentDescription = "Value $value" }
            .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(value.toString(), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center,
                fontSize = if (digits <= FIXED_DIGITS) 16.sp else 14.sp, color = Color(0xff26343a))
        }
        val more = if (max == null) value + 1 else (value + 1..max).firstOrNull { !skips(it) }
        TipIconButton(Icons.Outlined.Add, if (more == null || more == value + 1) "One more" else "Up to $more", ring, enabled = more != null) { more?.let(set) }
    }
}

/** Why [text] can't be a value from [min] to [max] (null [max]: no most), or null when it can. */
fun numberProblem(text: String, min: Int, max: Int?): String? {
    val n = text.trim().toIntOrNull() ?: return if (text.isBlank()) "Write a number." else "Only whole numbers."
    return when {
        n < min -> "At least $min."
        max != null && n > max -> "At most $max."
        else -> null
    }
}

/** The range [min] to [max] in words: "From 0 to 5", "0 or more". */
fun numberRange(min: Int, max: Int?): String = if (max == null) "$min or more" else "From $min to $max"

/**
 * STK-023, STK-030 (owner gallery review, 2026-11-06): the numeric input for any value of a number, in − value +'s place:
 * [text] (at first the value, selected) in a field with the number keyboard, a check that takes it and a cross that keeps the
 * value as it was; under it the range, or in red why what is written can't be taken (the check greyed). [write] hears every change.
 */
@Composable
fun NumberEntry(value: Int, text: String, min: Int, max: Int?, write: (String) -> Unit, cancel: () -> Unit, set: (Int) -> Unit) {
    // Opened, the value is selected, to be written over; back with the panel's eye, what was written goes on where it was
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(if (text == value.toString()) 0 else text.length, text.length))) }
    val problem = numberProblem(field.text, min, max)
    val shown = problem?.takeIf { field.text.isNotBlank() }
    val focus = remember { FocusRequester() }
    fun done() { if (problem == null) set(field.text.trim().toInt()) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(field, { field = it.copy(text = it.text.filter { c -> c.isDigit() || c == '-' }.take(9)); write(field.text) },
                Modifier.width(120.dp).focusRequester(focus).semantics { contentDescription = "Number" },
                singleLine = true, isError = shown != null,
                textStyle = LocalTextStyle.current.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { done() }))
            val ring = Modifier.size(40.dp).border(1.dp, AutomatumViolet.copy(alpha = .5f), CircleShape)
            TipIconButton(Icons.Outlined.Check, "Use this number", ring, enabled = problem == null) { done() }
            TipIconButton(Icons.Outlined.Close, "Keep the number as it was", ring) { cancel() }
        }
        Text(shown ?: numberRange(min, max), fontSize = 11.sp,
            color = if (shown != null) MaterialTheme.colorScheme.error else Color(0xff4b5a5f))
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
