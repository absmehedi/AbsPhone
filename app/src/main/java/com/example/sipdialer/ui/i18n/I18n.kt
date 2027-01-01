package com.example.sipdialer.ui.i18n

import android.content.Context
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.example.sipdialer.R
import com.example.sipdialer.data.preferences.AppLanguage
import com.example.sipdialer.data.preferences.AppPreferences

/**
 * App language. The app is written in English; when Bengali is chosen in Settings, every text the
 * UI shows is looked up in res/raw/bn_strings.txt (English<TAB>Bengali, one per line). Texts
 * that are not in the table (numbers, names, server replies) are shown unchanged.
 */
object I18n {
    @Volatile private var table: Map<String, String> = emptyMap()

    val bengali: Boolean get() = AppPreferences.settings.value.language == AppLanguage.Bengali

    fun init(context: Context) {
        if (table.isNotEmpty()) return
        table = runCatching {
            context.applicationContext.resources.openRawResource(R.raw.bn_strings).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.mapNotNull { line ->
                    val tab = line.indexOf('\t')
                    if (tab <= 0) null else line.substring(0, tab).replace("\\n", "\n") to line.substring(tab + 1).replace("\\n", "\n")
                }.toMap()
            }
        }.getOrDefault(emptyMap())
    }

    /** Texts with a changing part (a count, a version, a name). */
    private val patterns: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        Regex("^Exported (\\d+) calls$") to { m -> "${m.groupValues[1]}টি কল এক্সপোর্ট হয়েছে" },
        Regex("^(\\d+) of (\\d+) ready$") to { m -> "${m.groupValues[2]}টির মধ্যে ${m.groupValues[1]}টি প্রস্তুত" },
        Regex("^Auto record on · (\\d+) saved$") to { m -> "অটো রেকর্ড চালু · ${m.groupValues[1]}টি সেভ করা" },
        Regex("^Manual · (\\d+) saved$") to { m -> "ম্যানুয়াল · ${m.groupValues[1]}টি সেভ করা" },
        Regex("^(\\d+) saved$") to { m -> "${m.groupValues[1]}টি সেভ করা" },
        Regex("^(.+) used$") to { m -> "${m.groupValues[1]} ব্যবহৃত" },
        Regex("^private app storage$") to { _ -> "অ্যাপের নিজস্ব স্টোরেজ" },
        Regex("^(\\d+) selected$") to { m -> "${m.groupValues[1]}টি নির্বাচিত" },
        Regex("^(\\d+) contacts with phone numbers$") to { m -> "ফোন নম্বরসহ ${m.groupValues[1]}টি কন্টাক্ট" },
        Regex("^(\\d+) calls\\. Choose a format:$") to { m -> "${m.groupValues[1]}টি কল। ফরম্যাট বেছে নিন:" },
        Regex("^You're up to date \\(version (.+)\\)$") to { m -> "অ্যাপ আপ-টু-ডেট আছে (ভার্সন ${m.groupValues[1]})" },
        Regex("^Abs Phone (.+) is ready\\.$") to { m -> "Abs Phone ${m.groupValues[1]} প্রস্তুত।" },
        Regex("^This version of Abs Phone is no longer supported\\. Install version (.+) to keep making calls\\.$") to { m ->
            "Abs Phone-এর এই ভার্সন আর চলবে না। কল চালিয়ে যেতে ভার্সন ${m.groupValues[1]} ইনস্টল করুন।"
        },
        Regex("^Downloading… (\\d+)%$") to { m -> "ডাউনলোড হচ্ছে… ${m.groupValues[1]}%" },
        Regex("^No speed dial on (.)\\. Set it in Settings › Speed dial$") to { m -> "${m.groupValues[1]}-এ স্পিড ডায়াল নেই। সেটিংস › স্পিড ডায়াল থেকে সেট করুন" },
        Regex("^On hold: (.+)$") to { m -> "হোল্ডে: ${m.groupValues[1]}" },
        Regex("^No results for \"(.+)\"$") to { m -> "\"${m.groupValues[1]}\"-এর কোনো ফল নেই" },
        Regex("^Updated (.+)$") to { m -> "আপডেট: ${m.groupValues[1]}" },
        Regex("^Starts with (.+)$") to { m -> "${m.groupValues[1]} দিয়ে শুরু" },
        Regex("^Added to key (.+)$") to { m -> "${m.groupValues[1]} কী-তে যোগ হয়েছে" },
        Regex("^Speed dial (.)$") to { m -> "স্পিড ডায়াল ${m.groupValues[1]}" },
        Regex("^Delete (\\d+) calls?\\?$") to { m -> "${m.groupValues[1]}টি কল মুছবেন?" },
        Regex("^Connect (.+) with (.+)\\? You will leave both calls\\.$") to { m ->
            "${m.groupValues[1]}-কে ${m.groupValues[2]}-এর সাথে যুক্ত করবেন? আপনি দুটি কল থেকেই বেরিয়ে যাবেন।"
        }
    )

    /** Translates [s] when Bengali is selected; otherwise returns it unchanged. */
    fun t(s: String): String = t(s, AppPreferences.settings.value.language)

    fun t(s: String, lang: AppLanguage): String {
        if (lang != AppLanguage.Bengali || s.isEmpty()) return s
        table[s]?.let { return it }
        // Texts joined from parts ("Registered · server reply", "On hold · 01:23") are translated part by part.
        if (s.contains(" · ")) return s.split(" · ").joinToString(" · ") { part -> table[part] ?: single(part) }
        return single(s)
    }

    private fun single(s: String): String {
        table[s]?.let { return it }
        for ((re, f) in patterns) re.matchEntire(s)?.let { return f(it) }
        return s
    }
}

/** The language the UI draws in; text recomposes when it changes, without leaving the screen. */
val LocalAppLanguage = androidx.compose.runtime.staticCompositionLocalOf { AppLanguage.English }

/** Shorthand for non-Compose places (toasts, notifications). */
fun tr(s: String): String = I18n.t(s)

/** Drop-in replacement for Material 3 Text that shows the text in the chosen language. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current
) = androidx.compose.material3.Text(
    I18n.t(text, LocalAppLanguage.current), modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
    textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style
)

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = mapOf(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) = androidx.compose.material3.Text(
    text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
    textAlign, lineHeight, overflow, softWrap, maxLines, minLines, inlineContent, onTextLayout, style
)
