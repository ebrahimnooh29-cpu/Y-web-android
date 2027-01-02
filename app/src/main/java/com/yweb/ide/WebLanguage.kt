package com.yweb.ide

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.component.EditorCompletionAdapter
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

class DarkPlusColorScheme : EditorColorScheme() {
    init {
        setColor(WHOLE_BACKGROUND, 0xFF1E1E1E.toInt())
        setColor(LINE_NUMBER_BACKGROUND, 0xFF1E1E1E.toInt())
        setColor(LINE_NUMBER, 0xFF6E7681.toInt())
        setColor(LINE_NUMBER_CURRENT, 0xFFD4D4D4.toInt())
        setColor(LINE_DIVIDER, 0xFF2B2B2B.toInt())
        setColor(CURRENT_LINE, 0xFF262A30.toInt())
        setColor(TEXT_NORMAL, 0xFFD4D4D4.toInt())
        setColor(KEYWORD, 0xFF569CD6.toInt())          // Blue: keywords, booleans, SQL
        setColor(ANNOTATION, 0xFFC586C0.toInt())       // Purple: control flow, @media, !important
        setColor(OPERATOR, 0xFFD4D4D4.toInt())         // Light grey: punctuation & operators
        setColor(LITERAL, 0xFFCE9178.toInt())          // Peach/Orange: strings, hex colors, CSS values
        setColor(COMMENT, 0xFF6A9955.toInt())          // Green: comments
        setColor(FUNCTION_NAME, 0xFFDCDCAA.toInt())    // Yellow: functions, CSS pseudo-classes
        setColor(IDENTIFIER_NAME, 0xFF9CDCFE.toInt())  // Sky blue: CSS properties, HTML attrs, JSON keys
        setColor(IDENTIFIER_VAR, 0xFF4FC1FF.toInt())   // Bright cyan: PHP $vars, CSS --vars
        setColor(HTML_TAG, 0xFF569CD6.toInt())         // Blue: HTML tags, <?php, ?>
        setColor(ATTRIBUTE_NAME, 0xFFD7BA7D.toInt())   // Gold: CSS selectors (.cls, #id, body, div)
        setColor(ATTRIBUTE_VALUE, 0xFFB5CEA8.toInt())  // Mint green: numbers & CSS units (40px, 2%)
        setColor(SELECTION_INSERT, 0xFF007ACC.toInt())
        setColor(SELECTION_HANDLE, 0xFF007ACC.toInt())
        setColor(SELECTED_TEXT_BACKGROUND, 0xFF264F78.toInt())
        setColor(MATCHED_TEXT_BACKGROUND, 0xFF3A3D41.toInt())
        setColor(COMPLETION_WND_BACKGROUND, 0xFF252526.toInt())
        setColor(COMPLETION_WND_CORNER, 0xFF3C3C3C.toInt())
        setColor(COMPLETION_WND_TEXT_PRIMARY, 0xFFFFFFFF.toInt())
        setColor(COMPLETION_WND_TEXT_SECONDARY, 0xFF9CDCFE.toInt())
        setColor(COMPLETION_WND_ITEM_CURRENT, 0xFF04395E.toInt())
        setColor(NON_PRINTABLE_CHAR, 0xFF4B5263.toInt())
    }
}

class YwebCompletionAdapter : EditorCompletionAdapter() {

    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    override fun getItemHeight(): Int = dp(context, 48)

    override fun getView(
        pos: Int,
        view: View?,
        parent: ViewGroup,
        isCurrentCursorPosition: Boolean
    ): View {
        val ctx = parent.context
        parent.layoutDirection = View.LAYOUT_DIRECTION_LTR
        if (parent is ListView) {
            parent.divider = ColorDrawable(0xFF333337.toInt())
            parent.dividerHeight = 1
            parent.setBackgroundColor(0xFF252526.toInt())
        }

        val item = getItem(pos)
        val row = (view as? LinearLayout) ?: LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            minimumHeight = dp(ctx, 48)
            setPadding(0, dp(ctx, 4), dp(ctx, 8), dp(ctx, 4))

            val accent = View(ctx).apply {
                tag = "accent"
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 3), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    rightMargin = dp(ctx, 6)
                }
            }
            val icon = ImageView(ctx).apply {
                tag = "icon"
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18)).apply {
                    rightMargin = dp(ctx, 7)
                }
            }
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val labelTv = TextView(ctx).apply {
                tag = "label"
                textSize = 11.6f
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val descTv = TextView(ctx).apply {
                tag = "desc"
                textSize = 9.5f
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(ctx, 1), 0, 0)
            }
            textCol.addView(labelTv)
            textCol.addView(descTv)

            addView(accent)
            addView(icon)
            addView(textCol)
        }

        val accent = row.findViewWithTag<View>("accent")
        val icon = row.findViewWithTag<ImageView>("icon")
        val labelTv = row.findViewWithTag<TextView>("label")
        val descTv = row.findViewWithTag<TextView>("desc")

        if (isCurrentCursorPosition) {
            row.setBackgroundColor(0xFF04395E.toInt())
            accent.setBackgroundColor(0xFF007ACC.toInt())
            labelTv.setTextColor(0xFFFFFFFF.toInt())
            labelTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            descTv.setTextColor(0xFF9CDCFE.toInt())
        } else {
            row.setBackgroundColor(0xFF252526.toInt())
            accent.setBackgroundColor(0x00000000)
            labelTv.setTextColor(0xFFE6E6E6.toInt())
            labelTv.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
            descTv.setTextColor(0xFF8E95A0.toInt())
        }

        if (item != null) {
            labelTv.text = item.label ?: ""
            val d = item.desc?.toString().orEmpty()
            if (d.isBlank()) {
                descTv.visibility = View.GONE
            } else {
                descTv.visibility = View.VISIBLE
                descTv.text = d
            }
            if (item.icon != null) {
                icon.visibility = View.VISIBLE
                icon.setImageDrawable(item.icon)
            } else {
                icon.visibility = View.INVISIBLE
            }
        }
        return row
    }
}

class WebLanguage(
    @Volatile var extension: String = "html",
    @Volatile var autoClosePairs: Boolean = true,
    private val symbolProvider: () -> ProjectSymbolSnapshot
) : EmptyLanguage() {

    private val analyzer = WebAnalyzeManager { extension }
    private val defaultPairs = SymbolPairMatch.DefaultSymbolPairs()
    private val emptyPairs = SymbolPairMatch()

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getSymbolPairs(): SymbolPairMatch = if (autoClosePairs) defaultPairs else emptyPairs

    override fun useTab(): Boolean = false

    private data class Candidate(
        val label: String,
        val desc: String,
        val prefixLen: Int,
        val commit: String,
        val kind: CompletionItemKind,
        val rank: Int
    )

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        val lineText = content.getLine(position.line)
        val col = position.column.coerceIn(0, lineText.length)
        val before = lineText.substring(0, col)
        val after = lineText.substring(col)
        val ext = extension.lowercase()
        val snapshot = symbolProvider()

        val mode = detectContextMode(content, position.line, before, ext)
        val candidates = ArrayList<Candidate>()
        val seen = HashSet<String>()

        fun addCandidate(
            label: String,
            desc: String,
            prefixLen: Int,
            commit: String,
            kind: CompletionItemKind,
            rank: Int = 10
        ) {
            if (seen.add(label)) {
                candidates.add(Candidate(label, desc, prefixLen, commit, kind, rank))
            }
        }

        fun matchRank(target: String, query: String, base: Int): Int? {
            if (query.isEmpty()) return base
            val t = target.lowercase()
            val q = query.lowercase()
            return when {
                t == q -> base
                t.startsWith(q) -> base + 1
                t.contains(q) -> base + 50
                else -> null
            }
        }

        // 0. Project file path completion inside src="...", href="...", action="...", require/include '...'
        val pathMatch = Regex(
            """(?:src|href|action|poster|data|require|require_once|include|include_once)\s*(?:=|\()\s*["']([^"']*)$""",
            RegexOption.IGNORE_CASE
        ).find(before)
        if (pathMatch != null) {
            val typed = pathMatch.groupValues[1]
            for (rel in snapshot.relativeFiles) {
                val r = matchRank(rel, typed, 0) ?: continue
                addCandidate(rel, "Project file", typed.length, rel, CompletionItemKind.Text, r)
            }
            emitAll(candidates, publisher)
            return
        }

        // 1. HTML class="..." / id="..." project CSS symbol completion
        if (mode == "html") {
            val classValMatch = Regex("""\bclass\s*=\s*["']([^"']*)$""", RegexOption.IGNORE_CASE).find(before)
            if (classValMatch != null) {
                val inside = classValMatch.groupValues[1]
                val tok = inside.substringAfterLast(' ')
                for (cls in snapshot.cssClasses) {
                    val r = matchRank(cls, tok, 0) ?: continue
                    addCandidate(cls, "Project CSS class", tok.length, cls, CompletionItemKind.Property, r)
                }
                emitAll(candidates, publisher)
                return
            }
            val idValMatch = Regex("""\bid\s*=\s*["']([^"']*)$""", RegexOption.IGNORE_CASE).find(before)
            if (idValMatch != null) {
                val tok = idValMatch.groupValues[1]
                for (idName in snapshot.cssIds) {
                    val r = matchRank(idName, tok, 0) ?: continue
                    addCandidate(idName, "Project HTML/CSS id", tok.length, idName, CompletionItemKind.Property, r)
                }
                emitAll(candidates, publisher)
                return
            }
        }

        // 2. Inline HTML style="..." attribute completion (CSS properties & values)
        if (mode == "html") {
            val styleAttrMatch = Regex("""\bstyle\s*=\s*["']([^"']*)$""", RegexOption.IGNORE_CASE).find(before)
            if (styleAttrMatch != null) {
                val styleInside = styleAttrMatch.groupValues[1]
                val lastDecl = styleInside.substringAfterLast(';')
                collectCssCompletions(
                    lastDecl, after, snapshot, true,
                    { l, d, p, c, k, r -> addCandidate(l, d, p, c, k, r) },
                    { t, q, b -> matchRank(t, q, b) }
                )
                emitAll(candidates, publisher)
                return
            }
        }

        // 3. CSS Mode (pure .css OR inside <style>...</style>)
        if (mode == "css") {
            collectCssCompletions(
                before, after, snapshot, false,
                { l, d, p, c, k, r -> addCandidate(l, d, p, c, k, r) },
                { t, q, b -> matchRank(t, q, b) }
            )
            emitAll(candidates, publisher)
            return
        }

        // 4. HTML Attribute Values & Tag Attributes
        if (mode == "html") {
            val attrValMatch = Regex("""<([A-Za-z][A-Za-z0-9-]*)\b[^>]*\b([A-Za-z-]+)\s*=\s*["']([^"']*)$""", RegexOption.IGNORE_CASE).find(before)
            if (attrValMatch != null) {
                val attr = attrValMatch.groupValues[2].lowercase()
                val typed = attrValMatch.groupValues[3]
                val values = htmlAttributeValues(attr)
                if (values.isNotEmpty()) {
                    for ((v, d) in values) {
                        val r = matchRank(v, typed, 0) ?: continue
                        addCandidate(v, "$attr • $d", typed.length, v, CompletionItemKind.Value, r)
                    }
                    emitAll(candidates, publisher)
                    return
                }
            }

            val attrMatch = Regex("""<([A-Za-z][A-Za-z0-9-]*)(?:\s+[^>]*)?\s+([A-Za-z-]*)$""").find(before)
            if (attrMatch != null) {
                val tag = attrMatch.groupValues[1].lowercase()
                val attrPrefix = attrMatch.groupValues[2]
                val allAttrs = htmlTagAttributes(tag) + commonHtmlAttributes
                for ((snippet, desc) in allAttrs) {
                    val key = snippet.substringBefore("=")
                    val r = matchRank(key, attrPrefix, 0) ?: continue
                    addCandidate(snippet, "$tag • $desc", attrPrefix.length, snippet, CompletionItemKind.Property, r)
                }
                emitAll(candidates, publisher)
                return
            }

            val tagOpenMatch = Regex("""<([A-Za-z][A-Za-z0-9-]*)$""").find(before)
            if (tagOpenMatch != null) {
                val typed = tagOpenMatch.groupValues[1]
                for (tag in htmlTags) {
                    val r = matchRank(tag, typed, 0) ?: continue
                    val commit = if (tag in htmlVoidTags) "$tag />" else "$tag></$tag>"
                    addCandidate("<$tag>", "HTML tag", typed.length, commit, CompletionItemKind.Snippet, r)
                }
                emitAll(candidates, publisher)
                return
            }

            if (before.trim() == "!") {
                addCandidate(
                    "! (HTML5)",
                    "HTML5 full page boilerplate",
                    1,
                    "<!DOCTYPE html>\n<html lang=\"ar\" dir=\"rtl\">\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>Document</title>\n</head>\n<body>\n  \n</body>\n</html>",
                    CompletionItemKind.Snippet,
                    0
                )
                emitAll(candidates, publisher)
                return
            }
        }

        // 5. PHP Mode ($vars, ->members, ::constants, functions & keywords)
        if (mode == "php") {
            val phpVarMatch = Regex("""(\$[A-Za-z0-9_]*)$""").find(before)
            if (phpVarMatch != null) {
                val typed = phpVarMatch.groupValues[1]
                val allVars = snapshot.phpVars + phpBuiltinVars
                for (v in allVars) {
                    val r = matchRank(v, typed, 0) ?: continue
                    if (v != typed || typed.length <= 2) {
                        addCandidate(v, "PHP variable", typed.length, v, CompletionItemKind.Variable, r)
                    }
                }
                emitAll(candidates, publisher)
                return
            }

            val arrowMatch = Regex("""->([A-Za-z_0-9]*)$""").find(before)
            if (arrowMatch != null) {
                val typed = arrowMatch.groupValues[1]
                for ((m, d) in phpObjectMembers) {
                    val key = m.substringBefore("(")
                    val r = matchRank(key, typed, 0) ?: continue
                    addCandidate(m, d, typed.length, m, if (m.contains("(")) CompletionItemKind.Method else CompletionItemKind.Property, r)
                }
                emitAll(candidates, publisher)
                return
            }

            val scopeMatch = Regex("""([A-Za-z_][A-Za-z0-9_]*)::([A-Za-z_0-9]*)$""").find(before)
            if (scopeMatch != null) {
                val cls = scopeMatch.groupValues[1]
                val typed = scopeMatch.groupValues[2]
                val items = if (cls.equals("PDO", ignoreCase = true)) pdoConstants else emptyList()
                for ((m, d) in items) {
                    val r = matchRank(m, typed, 0) ?: continue
                    addCandidate(m, d, typed.length, m, CompletionItemKind.Constant, r)
                }
                emitAll(candidates, publisher)
                return
            }
        }

        // 6. JS / TS Member Access after dot
        if (mode == "js") {
            val memberMatch = Regex("""([A-Za-z_$][A-Za-z0-9_$]*)\.([A-Za-z_$0-9]*)$""").find(before)
            if (memberMatch != null) {
                val obj = memberMatch.groupValues[1]
                val typed = memberMatch.groupValues[2]
                val list = jsMembersFor(obj)
                if (list.isNotEmpty()) {
                    for ((m, d) in list) {
                        val key = m.substringBefore("(")
                        val r = matchRank(key, typed, 0) ?: continue
                        addCandidate(m, "$obj • $d", typed.length, m, if (m.contains("(")) CompletionItemKind.Method else CompletionItemKind.Property, r)
                    }
                    emitAll(candidates, publisher)
                    return
                }
            }
        }

        // 7. General identifier prefix completion
        val wordMatch = Regex("""([A-Za-z_][A-Za-z0-9_-]*)$""").find(before) ?: return
        val prefix = wordMatch.groupValues[1]
        if (prefix.isEmpty()) return

        when (mode) {
            "php" -> {
                for (fn in snapshot.phpFunctions) {
                    val r = matchRank(fn, prefix, 0) ?: continue
                    addCandidate("$fn()", "Defined PHP function", prefix.length, "$fn()", CompletionItemKind.Function, r)
                }
                for (id in snapshot.jsIdentifiers) {
                    val r = matchRank(id, prefix, 3) ?: continue
                    addCandidate(id, "Project symbol", prefix.length, id, CompletionItemKind.Variable, r)
                }
                for ((kw, desc) in phpSnippets) {
                    val key = kw.substringBefore("(").substringBefore(" ").trim()
                    val r = matchRank(key, prefix, 5) ?: matchRank(kw, prefix, 15) ?: continue
                    addCandidate(kw, desc, prefix.length, kw, if (kw.contains("(")) CompletionItemKind.Function else CompletionItemKind.Keyword, r)
                }
            }
            "js" -> {
                for (id in snapshot.jsIdentifiers) {
                    if (id == prefix) continue
                    val r = matchRank(id, prefix, 0) ?: continue
                    addCandidate(id, "Defined symbol", prefix.length, id, CompletionItemKind.Variable, r)
                }
                for ((kw, desc) in jsSnippets) {
                    val key = kw.substringBefore("(").substringBefore(" ").trim()
                    val r = matchRank(key, prefix, 4) ?: matchRank(kw, prefix, 14) ?: continue
                    addCandidate(kw, desc, prefix.length, kw, if (kw.contains("(")) CompletionItemKind.Function else CompletionItemKind.Keyword, r)
                }
            }
            "sql" -> {
                for ((kw, desc) in sqlKeywords) {
                    val r = matchRank(kw, prefix, 0) ?: continue
                    addCandidate(kw, desc, prefix.length, kw, CompletionItemKind.Keyword, r)
                }
            }
            "json" -> {
                for ((kw, desc) in listOf("true" to "Boolean true", "false" to "Boolean false", "null" to "Null value")) {
                    val r = matchRank(kw, prefix, 0) ?: continue
                    addCandidate(kw, desc, prefix.length, kw, CompletionItemKind.Keyword, r)
                }
            }
            else -> {
                for (tag in htmlTags) {
                    val r = matchRank(tag, prefix, 0) ?: continue
                    val commit = if (tag in htmlVoidTags) "<$tag />" else "<$tag></$tag>"
                    addCandidate("<$tag>", "HTML tag", prefix.length, commit, CompletionItemKind.Snippet, r)
                }
                for (cls in snapshot.cssClasses) {
                    val r = matchRank(cls, prefix, 6) ?: continue
                    addCandidate(cls, "CSS class", prefix.length, cls, CompletionItemKind.Property, r)
                }
                if (prefix.startsWith("ht", ignoreCase = true) || prefix.startsWith("do", ignoreCase = true)) {
                    addCandidate(
                        "html5",
                        "HTML5 boilerplate",
                        prefix.length,
                        "<!DOCTYPE html>\n<html lang=\"ar\" dir=\"rtl\">\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>Document</title>\n</head>\n<body>\n  \n</body>\n</html>",
                        CompletionItemKind.Snippet,
                        2
                    )
                }
            }
        }

        emitAll(candidates, publisher)
    }

    private fun emitAll(candidates: List<Candidate>, publisher: CompletionPublisher) {
        val sorted = candidates.sortedWith(compareBy<Candidate> { it.rank }.thenBy { it.label.lowercase() })
        for (c in sorted) {
            val item = SimpleCompletionItem(c.label, c.desc, c.prefixLen, c.commit)
            item.kind(c.kind)
            publisher.addItem(item)
        }
    }

    private fun collectCssCompletions(
        before: String,
        after: String,
        snapshot: ProjectSymbolSnapshot,
        isInlineStyle: Boolean,
        addCandidate: (String, String, Int, String, CompletionItemKind, Int) -> Unit,
        matchRank: (String, String, Int) -> Int?
    ) {
        val valueMatch = Regex("""([A-Za-z-]+)\s*:\s*([^;{}]*)$""").find(before)
        if (valueMatch != null) {
            val prop = valueMatch.groupValues[1].lowercase()
            val afterColon = valueMatch.groupValues[2]
            val propKnown = prop in cssPropertyValueMap || cssPropertyEntries.any { it.first == prop } || prop.startsWith("--")

            val isLikelySelectorPseudo = !isInlineStyle && !propKnown && Regex("""(?:^|[\s,>+~.#*\]])([A-Za-z0-9_-]+)\s*:\s*$""").containsMatchIn(before)

            if (propKnown && !isLikelySelectorPseudo) {
                val hasTrailingSemi = after.trimStart().startsWith(";")
                val spacePrefix = if (afterColon.isEmpty() && !before.endsWith(" ")) " " else ""
                val tokenMatch = Regex("""([#A-Za-z0-9_().%-]*)$""").find(afterColon)
                val typedToken = tokenMatch?.groupValues?.get(1).orEmpty()

                val unitMatch = Regex("""^(-?\d+(?:\.\d+)?)([a-z%]*)$""", RegexOption.IGNORE_CASE).find(typedToken)
                if (unitMatch != null) {
                    val numPart = unitMatch.groupValues[1]
                    val unitTyped = unitMatch.groupValues[2]
                    for ((u, desc) in cssUnits) {
                        val r = matchRank(u, unitTyped, 0) ?: continue
                        val semi = if (hasTrailingSemi || isSingleShorthandTokenProp(prop)) "" else ";"
                        addCandidate("$numPart$u", desc, typedToken.length, "$spacePrefix$numPart$u$semi", CompletionItemKind.Value, r)
                    }
                }

                val directVals = cssPropertyValueMap[prop].orEmpty()
                val semiSuffix = if (hasTrailingSemi || isSingleShorthandTokenProp(prop)) "" else ";"
                for ((v, desc) in directVals) {
                    val r = matchRank(v, typedToken, 0) ?: continue
                    val commitVal = if (v.contains("(")) "$spacePrefix$v" else "$spacePrefix$v$semiSuffix"
                    addCandidate(v, "$prop • $desc", typedToken.length, commitVal, CompletionItemKind.Value, r)
                }

                if (prop in cssColorProps || prop.contains("color") || prop.contains("border") || prop.contains("background") || prop.contains("shadow")) {
                    for ((c, desc) in cssColorValues) {
                        val r = matchRank(c, typedToken, 8) ?: continue
                        val commitVal = if (c.contains("(")) "$spacePrefix$c" else "$spacePrefix$c$semiSuffix"
                        addCandidate(c, desc, typedToken.length, commitVal, CompletionItemKind.Value, r)
                    }
                }

                for ((u, desc) in cssGlobalValues) {
                    val r = matchRank(u, typedToken, 20) ?: continue
                    val commitVal = if (u == "!important" || u.contains("(")) "$spacePrefix$u" else "$spacePrefix$u$semiSuffix"
                    addCandidate(u, desc, typedToken.length, commitVal, CompletionItemKind.Keyword, r)
                }
                return
            }
        }

        if (!isInlineStyle) {
            val atMatch = Regex("""@([A-Za-z-]*)$""").find(before)
            if (atMatch != null) {
                val typed = atMatch.groupValues[1]
                for ((rule, commit, desc) in cssAtRules) {
                    val r = matchRank(rule.removePrefix("@"), typed, 0) ?: continue
                    addCandidate(rule, desc, typed.length + 1, commit, CompletionItemKind.Keyword, r)
                }
                return
            }

            val pseudoMatch = Regex("""(::?)([A-Za-z-]*)$""").find(before)
            if (pseudoMatch != null) {
                val colons = pseudoMatch.groupValues[1]
                val typed = pseudoMatch.groupValues[2]
                for ((ps, desc) in cssPseudos) {
                    if (colons == "::" && !ps.startsWith("::")) continue
                    val r = matchRank(ps.removePrefix(colons), typed, 0) ?: continue
                    addCandidate(ps, desc, colons.length + typed.length, ps, CompletionItemKind.Keyword, r)
                }
                return
            }

            val classMatch = Regex("""\.([A-Za-z0-9_-]*)$""").find(before)
            if (classMatch != null) {
                val typed = classMatch.groupValues[1]
                for (cls in snapshot.cssClasses) {
                    val r = matchRank(cls, typed, 0) ?: continue
                    addCandidate(".$cls", "CSS class selector", typed.length + 1, ".$cls", CompletionItemKind.Class, r)
                }
                return
            }
            val idMatch = Regex("""#([A-Za-z0-9_-]*)$""").find(before)
            if (idMatch != null) {
                val typed = idMatch.groupValues[1]
                for (idName in snapshot.cssIds) {
                    val r = matchRank(idName, typed, 0) ?: continue
                    addCandidate("#$idName", "CSS ID selector", typed.length + 1, "#$idName", CompletionItemKind.Class, r)
                }
                return
            }
        }

        val propMatch = Regex("""([A-Za-z-][A-Za-z0-9-]*)$""").find(before) ?: return
        val prefix = propMatch.groupValues[1]

        for ((snip, desc) in cssQuickSnippets) {
            val r = matchRank(snip, prefix, 0) ?: continue
            addCandidate(snip, desc, prefix.length, snip, CompletionItemKind.Snippet, r)
        }
        for ((prop, desc) in cssPropertyEntries) {
            val r = matchRank(prop, prefix, 2) ?: continue
            addCandidate("$prop: ", desc, prefix.length, "$prop: ", CompletionItemKind.Property, r)
        }
        if (!isInlineStyle) {
            for (cls in snapshot.cssClasses) {
                val r = matchRank(cls, prefix, 12) ?: continue
                addCandidate(".$cls", "Project CSS class", prefix.length, ".$cls", CompletionItemKind.Class, r)
            }
        }
    }

    private fun isSingleShorthandTokenProp(prop: String): Boolean = prop in setOf(
        "border", "border-top", "border-right", "border-bottom", "border-left", "outline",
        "font", "background", "margin", "padding", "box-shadow", "text-shadow",
        "transition", "animation", "flex", "grid", "grid-template-columns", "grid-template-rows",
        "gap", "border-radius", "transform", "filter", "backdrop-filter", "font-family"
    )

    private fun findLastPhpOpen(ctx: String): Int {
        var idx = ctx.lastIndexOf("<?")
        while (idx >= 0) {
            if (!ctx.startsWith("<?xml", idx, ignoreCase = true)) {
                return idx
            }
            if (idx == 0) break
            idx = ctx.lastIndexOf("<?", idx - 1)
        }
        return -1
    }

    private fun detectContextMode(content: ContentReference, lineIdx: Int, beforeOnLine: String, ext: String): String {
        if (ext == "css") return "css"
        if (ext == "sql") return "sql"
        if (ext == "json") return "json"
        if (ext in setOf("js", "mjs", "ts")) return "js"

        val startLine = (lineIdx - 350).coerceAtLeast(0)
        val sb = StringBuilder()
        for (i in startLine until lineIdx) {
            sb.append(content.getLine(i)).append('\n')
        }
        sb.append(beforeOnLine)
        val ctx = sb.toString()

        // v4.2.1: sequential scan of <? ?> / <script> / <style> boundaries so
        // the innermost region wins. The old lastIndexOf comparison returned
        // "html" for pure-PHP files that merely contain the text "<script"
        // inside a PHP string, offering HTML attribute completions there.
        var mode = if (ext == "php") "php" else "html"
        var i = 0
        val n = ctx.length
        while (i < n) {
            when {
                ctx.startsWith("<?xml", i, ignoreCase = true) -> i += 5
                ctx.startsWith("<?=", i) || ctx.startsWith("<?php", i, ignoreCase = true) ||
                    ctx.startsWith("<?", i) -> { mode = "php"; i += 2 }
                ctx.startsWith("?>", i) -> { mode = "html"; i += 2 }
                ctx.startsWith("<script", i, ignoreCase = true) -> { mode = "js"; i += 7 }
                ctx.startsWith("</script>", i, ignoreCase = true) -> { mode = if (ext == "php") "php" else "html"; i += 9 }
                ctx.startsWith("<style", i, ignoreCase = true) -> { mode = "css"; i += 6 }
                ctx.startsWith("</style>", i, ignoreCase = true) -> { mode = if (ext == "php") "php" else "html"; i += 8 }
                else -> i++
            }
        }
        return mode
    }

    companion object {
        fun getQuickChipsForContext(mode: String, lineBeforeCursor: String): List<String> {
            if (mode == "css") {
                val vm = Regex("""([A-Za-z-]+)\s*:\s*([^;{}]*)$""").find(lineBeforeCursor)
                if (vm != null) {
                    val prop = vm.groupValues[1].lowercase()
                    val vals = cssPropertyValueMap[prop]
                    if (!vals.isNullOrEmpty()) {
                        return vals.take(14).map { (v, _) ->
                            if (v.contains("(")) v else "$v;"
                        }
                    }
                    if (prop in cssColorProps || prop.contains("color") || prop.contains("background")) {
                        return listOf("#1e1e1e;", "#ffffff;", "#007acc;", "rgb(, , )", "rgba(, , , )", "var(--)", "transparent;")
                    }
                }
                return listOf("display: flex;", "display: grid;", "justify-content: center;", "align-items: center;", "gap: 12px;", "border-radius: 8px;", "padding: 12px;", "margin: 0;", "color: #fff;", "background: #1e1e1e;")
            }
            return when (mode) {
                "js" -> listOf("console.log();", "fetch(\"api.php\")", "const ", "let ", "async function () {}", "document.querySelector(\"\")", "addEventListener(\"click\", () => {})")
                "php" -> listOf(
                    "->prepare(\$sql);", "->execute([]);", "->fetchAll(PDO::FETCH_ASSOC)", "->fetch_assoc()",
                    "\$_POST['']", "\$_GET['']", "\$_REQUEST['']", "\$_FILES['']",
                    "json_encode()", "json_decode(\$raw, true)", "header(\"Content-Type: application/json\");",
                    "http_response_code(200);", "isset(\$x) ? ", "empty(\$x)", "trim(\$x)",
                    "filter_var(\$x, FILTER_VALIDATE_EMAIL)", "password_hash(\$pw, PASSWORD_DEFAULT)",
                    "session_start();", "try { } catch (Throwable \$e) { }", "throw new Exception('');",
                    "require_once __DIR__ . '/';", "echo htmlspecialchars(\$x, ENT_QUOTES, 'UTF-8');"
                )
                "sql" -> listOf("SELECT * FROM ", "WHERE id = ?", "INSERT INTO ", "UPDATE ", "DELETE FROM ", "ORDER BY id DESC;", "NOT NULL", "PRIMARY KEY")
                "json" -> listOf("\"ok\": true", "\"items\": []", "\"name\": \"\"", "true", "false", "null")
                else -> listOf("class=\"\"", "id=\"\"", "href=\"style.css\"", "src=\"app.js\"", "method=\"POST\"", "type=\"text\"", "required", "placeholder=\"\"")
            }
        }

        val htmlVoidTags = setOf(
            "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr"
        )

        val htmlTags = listOf(
            "html", "head", "body", "title", "meta", "link", "style", "script", "noscript", "base",
            "header", "nav", "main", "section", "article", "aside", "footer", "address", "hgroup",
            "h1", "h2", "h3", "h4", "h5", "h6", "p", "div", "span", "pre", "code", "blockquote", "hr", "br", "wbr",
            "a", "strong", "b", "em", "i", "u", "s", "small", "mark", "del", "ins", "sub", "sup", "abbr", "cite", "q", "kbd", "samp", "time",
            "ul", "ol", "li", "dl", "dt", "dd", "menu",
            "table", "caption", "colgroup", "col", "thead", "tbody", "tfoot", "tr", "th", "td",
            "form", "label", "input", "button", "select", "optgroup", "option", "textarea", "datalist", "fieldset", "legend", "output", "progress", "meter",
            "img", "picture", "source", "figure", "figcaption", "video", "audio", "track", "iframe", "canvas", "svg", "path", "circle", "rect", "embed", "object",
            "details", "summary", "dialog", "template", "slot", "center"
        )

        val commonHtmlAttributes = listOf(
            "id=\"\"" to "Unique element ID",
            "class=\"\"" to "CSS class list",
            "style=\"\"" to "Inline CSS style",
            "title=\"\"" to "Tooltip text",
            "dir=\"rtl\"" to "Right-to-left direction",
            "dir=\"ltr\"" to "Left-to-right direction",
            "lang=\"ar\"" to "Element language",
            "hidden" to "Hide element",
            "tabindex=\"0\"" to "Keyboard focus order",
            "draggable=\"true\"" to "Enable drag",
            "contenteditable=\"true\"" to "Editable element",
            "role=\"\"" to "ARIA role",
            "aria-label=\"\"" to "Accessible label",
            "data-id=\"\"" to "Custom data attribute",
            "onclick=\"\"" to "Click event handler",
            "onchange=\"\"" to "Change event handler",
            "oninput=\"\"" to "Input event handler",
            "onsubmit=\"\"" to "Submit event handler",
            "onkeydown=\"\"" to "KeyDown event handler"
        )

        fun htmlAttributeValues(attr: String): List<Pair<String, String>> = when (attr) {
            "type" -> listOf(
                "text" to "Single-line text", "password" to "Hidden password", "email" to "Email address",
                "number" to "Numeric input", "tel" to "Phone number", "url" to "Web URL",
                "search" to "Search field", "date" to "Date picker", "datetime-local" to "Date & time",
                "time" to "Time picker", "color" to "Color picker", "range" to "Range slider",
                "file" to "File upload", "checkbox" to "Checkbox", "radio" to "Radio button",
                "submit" to "Submit form", "reset" to "Reset form", "button" to "Plain button",
                "hidden" to "Hidden field", "module" to "ES JS module", "text/css" to "CSS MIME"
            )
            "method" -> listOf("POST" to "Send body data", "GET" to "Send via query string", "dialog" to "Close dialog")
            "enctype" -> listOf(
                "multipart/form-data" to "Required for file uploads",
                "application/x-www-form-urlencoded" to "Default form encoding",
                "text/plain" to "Plain text"
            )
            "target" -> listOf("_blank" to "New tab", "_self" to "Same frame", "_parent" to "Parent frame", "_top" to "Top window")
            "dir" -> listOf("rtl" to "Right to left (Arabic)", "ltr" to "Left to right (English)", "auto" to "Auto detect")
            "rel" -> listOf(
                "stylesheet" to "CSS stylesheet", "icon" to "Favicon", "noopener" to "Security",
                "noreferrer" to "Hide referrer", "preload" to "Preload asset", "preconnect" to "Early connection",
                "nofollow" to "SEO nofollow", "canonical" to "Canonical URL"
            )
            "loading" -> listOf("lazy" to "Load when visible", "eager" to "Load immediately")
            "decoding" -> listOf("async" to "Async image decode", "sync" to "Sync decode", "auto" to "Auto")
            "autocomplete" -> listOf("on" to "Enable", "off" to "Disable", "username" to "Username", "current-password" to "Current password", "new-password" to "New password", "email" to "Email")
            "crossorigin" -> listOf("anonymous" to "No credentials", "use-credentials" to "Send credentials")
            "lang" -> listOf("ar" to "Arabic", "en" to "English", "fr" to "French")
            "role" -> listOf("button" to "Button", "dialog" to "Dialog", "navigation" to "Nav", "main" to "Main", "alert" to "Alert", "tablist" to "Tabs", "tab" to "Tab")
            else -> emptyList()
        }

        fun htmlTagAttributes(tag: String): List<Pair<String, String>> = when (tag) {
            "form" -> listOf(
                "action=\"\"" to "Target handler URL", "method=\"POST\"" to "HTTP POST",
                "method=\"GET\"" to "HTTP GET", "enctype=\"multipart/form-data\"" to "File upload",
                "autocomplete=\"off\"" to "Disable autocomplete", "novalidate" to "Skip validation",
                "target=\"_self\"" to "Submit target"
            )
            "input" -> listOf(
                "type=\"text\"" to "Text field", "type=\"password\"" to "Password", "type=\"email\"" to "Email",
                "type=\"number\"" to "Number", "type=\"date\"" to "Date", "type=\"checkbox\"" to "Checkbox",
                "type=\"radio\"" to "Radio", "type=\"file\"" to "File picker", "type=\"submit\"" to "Submit",
                "type=\"hidden\"" to "Hidden", "name=\"\"" to "Field name", "value=\"\"" to "Field value",
                "placeholder=\"\"" to "Hint text", "required" to "Required", "checked" to "Checked",
                "disabled" to "Disabled", "readonly" to "Read only", "min=\"\"" to "Min value",
                "max=\"\"" to "Max value", "step=\"any\"" to "Decimal step", "maxlength=\"\"" to "Max length",
                "pattern=\"\"" to "Regex pattern", "accept=\"image/*\"" to "Accepted files",
                "multiple" to "Allow multiple", "list=\"\"" to "Datalist ID", "autofocus" to "Auto focus"
            )
            "a" -> listOf("href=\"\"" to "Link destination", "target=\"_blank\"" to "New tab", "rel=\"noopener\"" to "Security", "download" to "Download file")
            "img" -> listOf("src=\"\"" to "Image source", "alt=\"\"" to "Alt description", "width=\"\"" to "Width px", "height=\"\"" to "Height px", "loading=\"lazy\"" to "Lazy load", "decoding=\"async\"" to "Async decode")
            "script" -> listOf("src=\"\"" to "JS file path", "defer" to "Defer execution", "async" to "Async load", "type=\"module\"" to "ES Module", "crossorigin=\"anonymous\"" to "CORS")
            "link" -> listOf("rel=\"stylesheet\"" to "Stylesheet", "href=\"\"" to "File path", "rel=\"icon\"" to "Favicon", "type=\"image/png\"" to "MIME type")
            "button" -> listOf("type=\"button\"" to "Normal button", "type=\"submit\"" to "Submit form", "type=\"reset\"" to "Reset form", "disabled" to "Disabled", "name=\"\"" to "Name", "value=\"\"" to "Value")
            "textarea" -> listOf("name=\"\"" to "Name", "rows=\"4\"" to "Rows", "cols=\"30\"" to "Columns", "placeholder=\"\"" to "Hint", "required" to "Required", "maxlength=\"\"" to "Max chars", "readonly" to "Read only")
            "select" -> listOf("name=\"\"" to "Name", "required" to "Required", "multiple" to "Multi-select", "size=\"\"" to "Visible rows")
            "option" -> listOf("value=\"\"" to "Option value", "selected" to "Selected by default", "disabled" to "Disabled")
            "label" -> listOf("for=\"\"" to "Input element ID")
            "meta" -> listOf("charset=\"UTF-8\"" to "UTF-8 encoding", "name=\"viewport\"" to "Responsive viewport", "name=\"description\"" to "SEO description", "content=\"width=device-width, initial-scale=1.0\"" to "Viewport content", "http-equiv=\"\"" to "HTTP header")
            "table" -> listOf("border=\"1\"" to "Table border", "cellpadding=\"\"" to "Cell padding", "cellspacing=\"\"" to "Cell spacing")
            "td", "th" -> listOf("colspan=\"2\"" to "Merge columns", "rowspan=\"2\"" to "Merge rows", "scope=\"col\"" to "Header scope")
            "video", "audio" -> listOf("src=\"\"" to "Media source", "controls" to "Show controls", "autoplay" to "Auto play", "loop" to "Loop", "muted" to "Muted", "poster=\"\"" to "Thumbnail")
            "iframe" -> listOf("src=\"\"" to "Frame URL", "width=\"100%\"" to "Width", "height=\"400\"" to "Height", "loading=\"lazy\"" to "Lazy", "sandbox" to "Security sandbox", "allowfullscreen" to "Fullscreen")
            "html" -> listOf("lang=\"ar\"" to "Arabic", "dir=\"rtl\"" to "RTL", "lang=\"en\"" to "English", "dir=\"ltr\"" to "LTR")
            else -> emptyList()
        }

        val cssQuickSnippets = listOf(
            "display: flex;" to "Flexbox container",
            "display: grid;" to "CSS Grid container",
            "display: inline-block;" to "Inline block box",
            "display: block;" to "Block level element",
            "display: none;" to "Hide element completely",
            "justify-content: center;" to "Center along main axis",
            "justify-content: space-between;" to "Spread items evenly",
            "align-items: center;" to "Center along cross axis",
            "flex-direction: column;" to "Stack flex items vertically",
            "grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));" to "Responsive auto grid",
            "box-sizing: border-box;" to "Include padding & border in width",
            "border-radius: 8px;" to "Rounded corners",
            "box-shadow: 0 4px 12px rgba(0, 0, 0, 0.15);" to "Soft elevation shadow",
            "transition: all 0.25s ease;" to "Smooth transition"
        )

        val cssPropertyEntries = listOf(
            "align-content" to "Flex/Grid multi-line cross alignment",
            "align-items" to "Flex/Grid cross-axis alignment",
            "align-self" to "Override item cross-axis alignment",
            "all" to "Reset all CSS properties",
            "animation" to "Animation shorthand",
            "animation-delay" to "Delay before animation starts",
            "animation-direction" to "Animation playback direction",
            "animation-duration" to "Animation cycle length",
            "animation-fill-mode" to "Style before/after animation",
            "animation-iteration-count" to "Number of animation loops",
            "animation-name" to "Name of @keyframes rule",
            "animation-play-state" to "Running or paused",
            "animation-timing-function" to "Easing curve",
            "appearance" to "Native OS control appearance",
            "aspect-ratio" to "Preferred width/height ratio",
            "backdrop-filter" to "Blur/filter behind element",
            "backface-visibility" to "3D back face visibility",
            "background" to "Background shorthand",
            "background-attachment" to "Scroll/fixed background",
            "background-clip" to "Background painting area",
            "background-color" to "Element background color",
            "background-image" to "Image or gradient background",
            "background-origin" to "Background origin box",
            "background-position" to "Background image position",
            "background-repeat" to "Background repeat mode",
            "background-size" to "Background image scaling",
            "border" to "Border shorthand",
            "border-bottom" to "Bottom border shorthand",
            "border-bottom-color" to "Bottom border color",
            "border-bottom-left-radius" to "Bottom-left corner radius",
            "border-bottom-right-radius" to "Bottom-right corner radius",
            "border-bottom-style" to "Bottom border style",
            "border-bottom-width" to "Bottom border width",
            "border-collapse" to "Table border collapse mode",
            "border-color" to "Border color",
            "border-left" to "Left border shorthand",
            "border-left-color" to "Left border color",
            "border-left-style" to "Left border style",
            "border-left-width" to "Left border width",
            "border-radius" to "Corner rounding radius",
            "border-right" to "Right border shorthand",
            "border-right-color" to "Right border color",
            "border-right-style" to "Right border style",
            "border-right-width" to "Right border width",
            "border-spacing" to "Space between table borders",
            "border-style" to "Line style (solid/dashed/dotted)",
            "border-top" to "Top border shorthand",
            "border-top-color" to "Top border color",
            "border-top-left-radius" to "Top-left corner radius",
            "border-top-right-radius" to "Top-right corner radius",
            "border-top-style" to "Top border style",
            "border-top-width" to "Top border width",
            "border-width" to "Border thickness",
            "bottom" to "Bottom offset (positioned)",
            "box-shadow" to "Element drop shadow",
            "box-sizing" to "Box width/height calculation model",
            "caption-side" to "Table caption position",
            "caret-color" to "Text cursor color",
            "clear" to "Clear floated elements",
            "clip-path" to "Clip element to shape",
            "color" to "Text foreground color",
            "color-scheme" to "Light/dark UI hint",
            "column-gap" to "Space between columns",
            "columns" to "Multi-column count & width",
            "content" to "Generated content (::before/::after)",
            "cursor" to "Mouse pointer style",
            "direction" to "Text direction (rtl / ltr)",
            "display" to "Layout display mode (flex/grid/block/...)",
            "empty-cells" to "Show/hide empty table cells",
            "filter" to "Visual effects (blur/brightness/...)",
            "flex" to "Flex item grow/shrink/basis",
            "flex-basis" to "Initial flex item size",
            "flex-direction" to "Main axis direction",
            "flex-flow" to "Direction + wrap shorthand",
            "flex-grow" to "Flex growth factor",
            "flex-shrink" to "Flex shrink factor",
            "flex-wrap" to "Wrap flex items onto lines",
            "float" to "Float element left/right",
            "font" to "Font shorthand",
            "font-family" to "Font typeface stack",
            "font-size" to "Text size",
            "font-style" to "Normal / italic / oblique",
            "font-variant" to "Small-caps & font variants",
            "font-weight" to "Text boldness (100–900 / bold)",
            "gap" to "Row & column gap",
            "grid" to "Grid shorthand",
            "grid-area" to "Named or spanned grid area",
            "grid-auto-columns" to "Implicit column track size",
            "grid-auto-flow" to "Grid item auto-placement",
            "grid-auto-rows" to "Implicit row track size",
            "grid-column" to "Grid column start / end",
            "grid-row" to "Grid row start / end",
            "grid-template-areas" to "Named grid layout areas",
            "grid-template-columns" to "Explicit grid column tracks",
            "grid-template-rows" to "Explicit grid row tracks",
            "height" to "Element height",
            "inset" to "Top/right/bottom/left shorthand",
            "justify-content" to "Main-axis alignment",
            "justify-items" to "Grid item inline alignment",
            "justify-self" to "Override single grid item alignment",
            "left" to "Left offset (positioned)",
            "letter-spacing" to "Space between letters",
            "line-height" to "Height of text line box",
            "list-style" to "List marker shorthand",
            "list-style-position" to "Marker inside or outside",
            "list-style-type" to "Bullet/number marker style",
            "margin" to "Outer margin shorthand",
            "margin-block" to "Vertical logical margin",
            "margin-bottom" to "Bottom outer margin",
            "margin-inline" to "Horizontal logical margin",
            "margin-left" to "Left outer margin",
            "margin-right" to "Right outer margin",
            "margin-top" to "Top outer margin",
            "max-height" to "Maximum element height",
            "max-width" to "Maximum element width",
            "min-height" to "Minimum element height",
            "min-width" to "Minimum element width",
            "object-fit" to "Image/video resize fit mode",
            "object-position" to "Replaced content alignment",
            "opacity" to "Element transparency (0–1)",
            "order" to "Flex/Grid visual order",
            "outline" to "Focus/outer ring shorthand",
            "outline-color" to "Outline color",
            "outline-offset" to "Gap between border and outline",
            "outline-style" to "Outline line style",
            "outline-width" to "Outline thickness",
            "overflow" to "Overflow clipping/scrolling",
            "overflow-wrap" to "Break long words to fit",
            "overflow-x" to "Horizontal overflow behavior",
            "overflow-y" to "Vertical overflow behavior",
            "padding" to "Inner padding shorthand",
            "padding-block" to "Vertical logical padding",
            "padding-bottom" to "Bottom inner padding",
            "padding-inline" to "Horizontal logical padding",
            "padding-left" to "Left inner padding",
            "padding-right" to "Right inner padding",
            "padding-top" to "Top inner padding",
            "place-content" to "Align + justify content shorthand",
            "place-items" to "Align + justify items shorthand",
            "place-self" to "Align + justify self shorthand",
            "pointer-events" to "Control mouse/touch targeting",
            "position" to "Positioning scheme (static/relative/absolute/fixed/sticky)",
            "resize" to "User-resizable box",
            "right" to "Right offset (positioned)",
            "row-gap" to "Space between rows",
            "scroll-behavior" to "Smooth or auto scrolling",
            "table-layout" to "Table column sizing algorithm",
            "text-align" to "Horizontal text alignment",
            "text-decoration" to "Underline / line-through / none",
            "text-decoration-color" to "Decoration line color",
            "text-indent" to "First-line indentation",
            "text-overflow" to "Clip or ellipsis overflow text",
            "text-shadow" to "Text drop shadow",
            "text-transform" to "Uppercase / lowercase / capitalize",
            "top" to "Top offset (positioned)",
            "transform" to "2D/3D scale/rotate/translate",
            "transform-origin" to "Pivot point for transform",
            "transition" to "Smooth property transition",
            "transition-delay" to "Delay before transition",
            "transition-duration" to "Duration of transition",
            "transition-property" to "Property to animate",
            "transition-timing-function" to "Transition easing curve",
            "unicode-bidi" to "Bidi text algorithm control",
            "user-select" to "Allow/disallow text selection",
            "vertical-align" to "Inline/table vertical alignment",
            "visibility" to "Show or hide keeping space",
            "white-space" to "Whitespace & wrapping mode",
            "width" to "Element width",
            "word-break" to "How words break across lines",
            "word-spacing" to "Space between words",
            "word-wrap" to "Legacy alias of overflow-wrap",
            "writing-mode" to "Horizontal/vertical writing flow",
            "z-index" to "Stacking order index"
        )

        val cssPropertyValueMap: Map<String, List<Pair<String, String>>> = mapOf(
            "display" to listOf(
                "flex" to "Flexbox layout container",
                "grid" to "CSS Grid layout container",
                "block" to "Full-width block element",
                "inline" to "Inline flow element",
                "inline-block" to "Inline element with box dimensions",
                "inline-flex" to "Inline-level flex container",
                "inline-grid" to "Inline-level grid container",
                "none" to "Hide element and remove from layout",
                "contents" to "Flatten wrapper box",
                "flow-root" to "New block formatting context",
                "table" to "Behaves like <table>",
                "table-row" to "Behaves like <tr>",
                "table-cell" to "Behaves like <td>",
                "table-caption" to "Behaves like <caption>",
                "table-header-group" to "Behaves like <thead>",
                "table-row-group" to "Behaves like <tbody>",
                "table-footer-group" to "Behaves like <tfoot>",
                "inline-table" to "Inline-level table",
                "list-item" to "List item with marker"
            ),
            "position" to listOf(
                "static" to "Default normal document flow",
                "relative" to "Offset relative to normal position",
                "absolute" to "Relative to nearest positioned ancestor",
                "fixed" to "Fixed relative to viewport",
                "sticky" to "Switches between relative & fixed on scroll"
            ),
            "justify-content" to listOf(
                "flex-start" to "Align to start",
                "flex-end" to "Align to end",
                "center" to "Center items",
                "space-between" to "Equal space between items",
                "space-around" to "Equal space around items",
                "space-evenly" to "Identical gaps everywhere",
                "start" to "Logical start",
                "end" to "Logical end",
                "left" to "Physical left",
                "right" to "Physical right"
            ),
            "align-items" to listOf(
                "stretch" to "Fill container height/width",
                "center" to "Center on cross axis",
                "flex-start" to "Start of cross axis",
                "flex-end" to "End of cross axis",
                "baseline" to "Align text baselines",
                "start" to "Logical start",
                "end" to "Logical end"
            ),
            "align-content" to listOf(
                "stretch" to "Stretch lines", "center" to "Center lines",
                "flex-start" to "Pack at start", "flex-end" to "Pack at end",
                "space-between" to "Spread lines", "space-around" to "Space around lines",
                "space-evenly" to "Even gaps"
            ),
            "align-self" to listOf(
                "auto" to "Use parent align-items", "stretch" to "Stretch",
                "center" to "Center", "flex-start" to "Start",
                "flex-end" to "End", "baseline" to "Baseline"
            ),
            "place-items" to listOf("center" to "Center both axes", "start" to "Start", "end" to "End", "stretch" to "Stretch"),
            "place-content" to listOf("center" to "Center both axes", "space-between" to "Space between", "space-evenly" to "Space evenly"),
            "flex-direction" to listOf(
                "row" to "Horizontal (default)",
                "row-reverse" to "Reversed horizontal",
                "column" to "Vertical stack",
                "column-reverse" to "Reversed vertical"
            ),
            "flex-wrap" to listOf("nowrap" to "Single line", "wrap" to "Wrap to multiple lines", "wrap-reverse" to "Wrap upwards"),
            "overflow" to listOf("visible" to "Show overflow", "hidden" to "Clip overflow", "scroll" to "Always show scrollbars", "auto" to "Scroll only when needed", "clip" to "Strict clip"),
            "overflow-x" to listOf("visible" to "Show", "hidden" to "Clip", "scroll" to "Always scroll", "auto" to "Auto scroll", "clip" to "Strict clip"),
            "overflow-y" to listOf("visible" to "Show", "hidden" to "Clip", "scroll" to "Always scroll", "auto" to "Auto scroll", "clip" to "Strict clip"),
            "text-align" to listOf("right" to "Align right", "left" to "Align left", "center" to "Center text", "justify" to "Justify lines", "start" to "Logical start (RTL-aware)", "end" to "Logical end (RTL-aware)"),
            "text-decoration" to listOf("none" to "Remove underline", "underline" to "Underline", "overline" to "Overline", "line-through" to "Strikethrough", "underline dashed" to "Dashed underline"),
            "text-transform" to listOf("none" to "Original case", "uppercase" to "ALL CAPS", "lowercase" to "all lowercase", "capitalize" to "Capitalize Each Word"),
            "text-overflow" to listOf("clip" to "Cut off text", "ellipsis" to "Show ... truncation"),
            "direction" to listOf("rtl" to "Right-to-left (Arabic)", "ltr" to "Left-to-right (English)"),
            "unicode-bidi" to listOf("normal" to "Normal", "embed" to "Embed", "isolate" to "Isolate", "bidi-override" to "Override"),
            "font-weight" to listOf(
                "normal" to "400 regular", "bold" to "700 bold", "bolder" to "Heavier than parent", "lighter" to "Lighter than parent",
                "100" to "Thin", "200" to "Extra Light", "300" to "Light", "400" to "Regular",
                "500" to "Medium", "600" to "Semi Bold", "700" to "Bold", "800" to "Extra Bold", "900" to "Black"
            ),
            "font-style" to listOf("normal" to "Upright", "italic" to "Italic", "oblique" to "Slanted"),
            "font-size" to listOf("small" to "Small", "medium" to "Medium", "large" to "Large", "x-large" to "Extra large", "12px" to "12px", "14px" to "14px", "16px" to "16px (base)", "18px" to "18px", "20px" to "20px", "24px" to "24px", "1rem" to "1rem", "1.25rem" to "1.25rem", "clamp(1rem, 2.5vw, 2rem)" to "Fluid size"),
            "font-family" to listOf(
                "'Segoe UI', Tahoma, Geneva, Verdana, sans-serif" to "Clean modern sans",
                "system-ui, -apple-system, sans-serif" to "System UI font",
                "Arial, Helvetica, sans-serif" to "Classic sans-serif",
                "'Courier New', Courier, monospace" to "Monospace code font",
                "Georgia, serif" to "Classic serif",
                "sans-serif" to "Generic sans-serif",
                "serif" to "Generic serif",
                "monospace" to "Generic monospace"
            ),
            "box-sizing" to listOf("border-box" to "Include padding & border", "content-box" to "Content only (default)"),
            "visibility" to listOf("visible" to "Visible", "hidden" to "Hidden (keeps space)", "collapse" to "Collapse table rows"),
            "cursor" to listOf(
                "pointer" to "Clickable hand", "default" to "Arrow", "text" to "I-beam text",
                "not-allowed" to "Blocked icon", "move" to "Move cross", "grab" to "Open hand",
                "grabbing" to "Closed hand", "wait" to "Busy spinner", "progress" to "Working",
                "help" to "Question mark", "crosshair" to "Crosshair", "zoom-in" to "Zoom in",
                "zoom-out" to "Zoom out", "none" to "Hide cursor"
            ),
            "border-style" to listOf("solid" to "Solid line", "dashed" to "Dashed line", "dotted" to "Dotted line", "double" to "Double line", "groove" to "3D groove", "ridge" to "3D ridge", "inset" to "3D inset", "outset" to "3D outset", "none" to "No border"),
            "border" to listOf("none" to "No border", "1px solid #ccc" to "Thin light border", "1px solid #3c3c3c" to "Dark UI border", "2px solid #007acc" to "Accent border", "solid" to "Solid style", "dashed" to "Dashed style", "dotted" to "Dotted style"),
            "border-collapse" to listOf("collapse" to "Merge adjacent borders", "separate" to "Keep borders separate"),
            "table-layout" to listOf("auto" to "Size by content", "fixed" to "Equal/explicit column widths"),
            "float" to listOf("none" to "No float", "left" to "Float left", "right" to "Float right", "inline-start" to "Logical start", "inline-end" to "Logical end"),
            "clear" to listOf("none" to "No clear", "left" to "Clear left", "right" to "Clear right", "both" to "Clear both"),
            "white-space" to listOf("normal" to "Wrap normally", "nowrap" to "Single line (no wrap)", "pre" to "Preserve whitespace", "pre-wrap" to "Preserve & wrap", "pre-line" to "Collapse spaces, keep newlines"),
            "word-break" to listOf("normal" to "Default", "break-all" to "Break anywhere", "keep-all" to "Don't break words", "break-word" to "Break long words"),
            "overflow-wrap" to listOf("normal" to "Default", "break-word" to "Wrap long words", "anywhere" to "Break anywhere"),
            "word-wrap" to listOf("normal" to "Default", "break-word" to "Wrap long words"),
            "object-fit" to listOf("cover" to "Crop to fill", "contain" to "Fit entirely inside", "fill" to "Stretch to fill", "none" to "Original size", "scale-down" to "Smaller of none/contain"),
            "background-size" to listOf("cover" to "Fill covering area", "contain" to "Fit inside area", "auto" to "Natural size", "100% 100%" to "Stretch full"),
            "background-repeat" to listOf("no-repeat" to "Single image", "repeat" to "Tile both ways", "repeat-x" to "Tile horizontally", "repeat-y" to "Tile vertically", "space" to "Evenly spaced tiles", "round" to "Scaled tiles"),
            "background-position" to listOf("center" to "Center", "top" to "Top", "bottom" to "Bottom", "left" to "Left", "right" to "Right", "top center" to "Top center", "center bottom" to "Bottom center"),
            "background-attachment" to listOf("scroll" to "Scroll with content", "fixed" to "Fixed to viewport", "local" to "Scroll inside element"),
            "pointer-events" to listOf("auto" to "Normal interaction", "none" to "Click-through"),
            "user-select" to listOf("auto" to "Default", "none" to "Prevent selection", "text" to "Selectable text", "all" to "Select all on click"),
            "list-style-type" to listOf("none" to "No bullet", "disc" to "Filled circle", "circle" to "Hollow circle", "square" to "Square", "decimal" to "1, 2, 3", "lower-alpha" to "a, b, c", "upper-roman" to "I, II, III", "arabic-indic" to "١، ٢، ٣"),
            "list-style-position" to listOf("outside" to "Outside text flow", "inside" to "Inside text flow"),
            "vertical-align" to listOf("baseline" to "Baseline", "top" to "Top", "middle" to "Middle", "bottom" to "Bottom", "text-top" to "Text top", "text-bottom" to "Text bottom", "sub" to "Subscript", "super" to "Superscript"),
            "resize" to listOf("none" to "Not resizable", "both" to "Resize both axes", "horizontal" to "Width only", "vertical" to "Height only"),
            "grid-auto-flow" to listOf("row" to "Fill rows", "column" to "Fill columns", "dense" to "Pack tightly", "row dense" to "Rows dense"),
            "grid-template-columns" to listOf("repeat(auto-fit, minmax(220px, 1fr))" to "Responsive auto-fit", "repeat(auto-fill, minmax(200px, 1fr))" to "Responsive auto-fill", "repeat(2, 1fr)" to "2 equal cols", "repeat(3, 1fr)" to "3 equal cols", "repeat(4, 1fr)" to "4 equal cols", "1fr 2fr" to "1:2 split"),
            "scroll-behavior" to listOf("smooth" to "Smooth scroll", "auto" to "Instant scroll"),
            "transition-timing-function" to listOf("ease" to "Default ease", "linear" to "Constant speed", "ease-in" to "Slow start", "ease-out" to "Slow end", "ease-in-out" to "Slow start & end", "cubic-bezier(0.4, 0, 0.2, 1)" to "Material curve"),
            "animation-fill-mode" to listOf("none" to "Default", "forwards" to "Keep final keyframe", "backwards" to "Apply start keyframe", "both" to "Both"),
            "animation-direction" to listOf("normal" to "Forward", "reverse" to "Backward", "alternate" to "Ping-pong", "alternate-reverse" to "Reverse ping-pong"),
            "animation-iteration-count" to listOf("infinite" to "Loop forever", "1" to "Once", "2" to "Twice"),
            "appearance" to listOf("none" to "Remove OS styling", "auto" to "OS default"),
            "margin" to listOf("0" to "Zero margin", "0 auto" to "Center horizontally", "auto" to "Auto margin", "8px" to "8px", "12px" to "12px", "16px" to "16px", "24px" to "24px"),
            "padding" to listOf("0" to "Zero padding", "8px" to "8px", "12px 16px" to "Button padding", "16px" to "16px", "20px" to "20px", "24px" to "24px"),
            "width" to listOf("100%" to "Full parent width", "auto" to "Automatic", "fit-content" to "Fit content", "max-content" to "Max content", "min-content" to "Min content", "100vw" to "Viewport width"),
            "height" to listOf("100%" to "Full parent height", "100vh" to "Full viewport height", "100dvh" to "Dynamic viewport height", "auto" to "Automatic", "fit-content" to "Fit content"),
            "color-scheme" to listOf("dark" to "Dark mode UI", "light" to "Light mode UI", "light dark" to "Adaptive"),
            "content" to listOf("\"\"" to "Empty pseudo content", "attr()" to "Element attribute value"),
            "transform" to listOf("translate()" to "Move X/Y", "scale()" to "Scale size", "rotate()" to "Rotate angle", "translateY(-4px)" to "Hover lift", "translate(-50%, -50%)" to "Center absolute element")
        )

        val cssColorProps = setOf(
            "color", "background", "background-color", "border-color",
            "border-top-color", "border-right-color", "border-bottom-color", "border-left-color",
            "outline-color", "caret-color", "text-decoration-color", "fill", "stroke"
        )

        val cssColorValues = listOf(
            "transparent" to "Transparent", "currentColor" to "Inherit text color",
            "rgb()" to "RGB color function", "rgba()" to "RGBA with alpha",
            "hsl()" to "HSL color function", "hsla()" to "HSLA with alpha",
            "linear-gradient()" to "Linear gradient", "radial-gradient()" to "Radial gradient",
            "white" to "#FFFFFF", "black" to "#000000", "red" to "#FF0000",
            "green" to "#008000", "blue" to "#0000FF", "yellow" to "#FFFF00",
            "orange" to "#FFA500", "purple" to "#800080", "gray" to "#808080",
            "aliceblue" to "#F0F8FF", "whitesmoke" to "#F5F5F5", "slategray" to "#708090",
            "cornflowerblue" to "#6495ED", "royalblue" to "#4169E1", "dodgerblue" to "#1E90FF",
            "teal" to "#008080", "aqua" to "#00FFFF", "crimson" to "#DC143C",
            "gold" to "#FFD700", "navy" to "#000080", "indigo" to "#4B0082",
            "tomato" to "#FF6347", "coral" to "#FF7F50", "silver" to "#C0C0C0"
        )

        val cssGlobalValues = listOf(
            "!important" to "Override cascade specificity",
            "var(--)" to "CSS custom variable",
            "calc()" to "CSS math calculation",
            "inherit" to "Inherit from parent",
            "initial" to "Reset to spec default",
            "unset" to "Inherit or reset",
            "revert" to "Revert to browser default"
        )

        val cssUnits = listOf(
            "px" to "Pixels", "%" to "Percentage", "rem" to "Root em", "em" to "Relative em",
            "vh" to "Viewport height %", "vw" to "Viewport width %", "dvh" to "Dynamic viewport height",
            "vmin" to "Smaller viewport dim", "vmax" to "Larger viewport dim", "fr" to "Grid fraction",
            "ch" to "Character width", "pt" to "Print points", "deg" to "Degrees",
            "s" to "Seconds", "ms" to "Milliseconds"
        )

        val cssAtRules = listOf(
            Triple("@media", "@media (max-width: 768px) {\n  \n}", "Responsive media query"),
            Triple("@keyframes", "@keyframes fadeIn {\n  from { opacity: 0; }\n  to { opacity: 1; }\n}", "CSS animation frames"),
            Triple("@import", "@import url(\"\");", "Import stylesheet"),
            Triple("@font-face", "@font-face {\n  font-family: \"\";\n  src: url(\"\");\n}", "Custom web font"),
            Triple("@supports", "@supports (display: grid) {\n  \n}", "Feature query"),
            Triple("@charset", "@charset \"UTF-8\";", "Stylesheet encoding"),
            Triple("@layer", "@layer base {\n  \n}", "Cascade layer"),
            Triple("@container", "@container (min-width: 400px) {\n  \n}", "Container query"),
            Triple("@page", "@page {\n  size: A4;\n  margin: 15mm;\n}", "Print page rule")
        )

        val cssPseudos = listOf(
            ":hover" to "Mouse hover state", ":focus" to "Focused element",
            ":focus-visible" to "Keyboard focus ring", ":focus-within" to "Child is focused",
            ":active" to "Pressed/active state", ":visited" to "Visited link",
            ":link" to "Unvisited link", ":checked" to "Checked radio/checkbox",
            ":disabled" to "Disabled control", ":enabled" to "Enabled control",
            ":required" to "Required input", ":optional" to "Optional input",
            ":valid" to "Valid input", ":invalid" to "Invalid input",
            ":placeholder-shown" to "Placeholder visible", ":empty" to "No children",
            ":root" to "Document root (CSS variables)", ":first-child" to "First sibling",
            ":last-child" to "Last sibling", ":only-child" to "Only child",
            ":nth-child()" to "Match child by formula", ":nth-of-type()" to "Match type by formula",
            ":first-of-type" to "First of tag type", ":last-of-type" to "Last of tag type",
            ":not()" to "Negate selector", ":is()" to "Match any selector",
            ":where()" to "Zero-specificity match", ":has()" to "Parent relational selector",
            "::before" to "Insert content before", "::after" to "Insert content after",
            "::placeholder" to "Input placeholder style", "::selection" to "Selected text highlight",
            "::first-line" to "First line of block", "::first-letter" to "Drop cap first letter",
            "::marker" to "List bullet marker", "::backdrop" to "Dialog backdrop"
        )

        val jsSnippets = listOf(
            "const " to "Constant declaration", "let " to "Block variable", "var " to "Function variable",
            "function name() {}" to "Function declaration", "async function name() {}" to "Async function",
            "return " to "Return value", "if () {}" to "If condition", "else {}" to "Else branch",
            "for (let i = 0; i < arr.length; i++) {}" to "For loop",
            "for (const item of items) {}" to "For-of loop",
            "while () {}" to "While loop", "switch () {}" to "Switch statement",
            "try {\n  \n} catch (err) {\n  console.error(err);\n}" to "Try/catch block",
            "class Name {}" to "ES6 class", "import  from \"\";" to "ES import", "export default " to "ES export",
            "console.log()" to "Log message", "console.error()" to "Log error",
            "console.warn()" to "Log warning", "console.table()" to "Display table",
            "document.querySelector(\"\")" to "Find first matching element",
            "document.querySelectorAll(\"\")" to "Find all matching elements",
            "document.getElementById(\"\")" to "Get element by ID",
            "document.createElement(\"\")" to "Create DOM element",
            "document.addEventListener(\"DOMContentLoaded\", () => {})" to "Wait for DOM ready",
            "addEventListener(\"click\", (e) => {})" to "Attach event listener",
            "preventDefault()" to "Prevent default action",
            "classList.add(\"\")" to "Add CSS class", "classList.remove(\"\")" to "Remove CSS class",
            "classList.toggle(\"\")" to "Toggle CSS class", "textContent" to "Safe element text",
            "innerHTML" to "Element HTML markup", "appendChild()" to "Append child node",
            "fetch(\"api.php\")" to "HTTP Fetch API",
            "fetch(\"api.php\", { method: \"POST\", headers: { \"Content-Type\": \"application/json\" }, body: JSON.stringify({}) })" to "POST JSON request",
            "JSON.stringify()" to "Object to JSON string", "JSON.parse()" to "JSON string to object",
            "localStorage.setItem(\"\", \"\")" to "Save to localStorage",
            "localStorage.getItem(\"\")" to "Read from localStorage",
            "localStorage.removeItem(\"\")" to "Delete from localStorage",
            "sessionStorage.setItem(\"\", \"\")" to "Save to sessionStorage",
            "sessionStorage.getItem(\"\")" to "Read from sessionStorage",
            "setTimeout(() => {}, 1000)" to "Run once after delay",
            "setInterval(() => {}, 1000)" to "Run repeatedly",
            "clearTimeout()" to "Cancel timeout", "clearInterval()" to "Cancel interval",
            "alert(\"\")" to "Alert popup", "confirm(\"\")" to "Confirm dialog", "prompt(\"\")" to "Prompt dialog",
            "parseInt()" to "Parse integer", "parseFloat()" to "Parse decimal",
            "Number()" to "Convert to number", "String()" to "Convert to string",
            "Array.isArray()" to "Check if array", "Object.keys()" to "Get object keys",
            "Object.values()" to "Get object values", "Object.entries()" to "Get key-value pairs",
            "Promise.all([])" to "Wait for multiple promises",
            "new FormData()" to "Form multipart payload", "new Date()" to "Current date/time",
            "Math.floor()" to "Round down", "Math.round()" to "Round nearest", "Math.random()" to "Random 0..1",
            "await " to "Await Promise", "true" to "Boolean true", "false" to "Boolean false", "null" to "Null", "undefined" to "Undefined"
        )

        fun jsMembersFor(obj: String): List<Pair<String, String>> = when (obj) {
            "console" -> listOf("log()" to "Print message", "error()" to "Print error", "warn()" to "Print warning", "info()" to "Print info", "table()" to "Print table", "clear()" to "Clear console")
            "document" -> listOf("querySelector(\"\")" to "First CSS match", "querySelectorAll(\"\")" to "All CSS matches", "getElementById(\"\")" to "Find by ID", "getElementsByClassName(\"\")" to "Find by class", "createElement(\"\")" to "Create element", "addEventListener(\"\", () => {})" to "Event listener", "body" to "<body> element", "head" to "<head> element", "title" to "Page title", "cookie" to "Document cookies")
            "localStorage", "sessionStorage" -> listOf("setItem(\"\", \"\")" to "Store key/value", "getItem(\"\")" to "Get value by key", "removeItem(\"\")" to "Remove key", "clear()" to "Clear all", "key()" to "Key at index", "length" to "Total stored keys")
            "JSON" -> listOf("stringify()" to "Serialize to JSON", "parse()" to "Parse JSON string")
            "Math" -> listOf("floor()" to "Round down", "ceil()" to "Round up", "round()" to "Round nearest", "random()" to "Random 0..1", "max()" to "Largest value", "min()" to "Smallest value", "abs()" to "Absolute value", "sqrt()" to "Square root", "pow()" to "Power", "PI" to "3.14159...")
            "Object" -> listOf("keys()" to "Own keys array", "values()" to "Own values array", "entries()" to "Key/value pairs", "assign()" to "Merge objects")
            "Array" -> listOf("isArray()" to "Check if array", "from()" to "Create from iterable")
            "window" -> listOf("localStorage" to "Persistent storage", "sessionStorage" to "Session storage", "location" to "URL location", "history" to "Browser history", "alert(\"\")" to "Alert", "confirm(\"\")" to "Confirm", "print()" to "Print page", "addEventListener(\"\", () => {})" to "Window listener", "innerWidth" to "Viewport width", "innerHeight" to "Viewport height")
            "location" -> listOf("href" to "Full URL", "reload()" to "Reload page", "pathname" to "Path part", "search" to "Query string", "assign(\"\")" to "Navigate")
            else -> emptyList()
        }

        val phpBuiltinVars = setOf(
            "\$_GET", "\$_POST", "\$_REQUEST", "\$_FILES", "\$_SESSION", "\$_COOKIE",
            "\$_SERVER", "\$_ENV", "\$conn", "\$pdo", "\$stmt", "\$result", "\$row",
            "\$host", "\$dbname", "\$username", "\$password", "\$dsn", "\$sql"
        )

        val phpObjectMembers = listOf(
            "query(\"\")" to "Execute SQL query",
            "prepare(\"\")" to "Prepare SQL statement",
            "bind_param(\"\", )" to "mysqli bind parameters",
            "send_long_data(, )" to "mysqli send BLOB chunk",
            "execute()" to "Execute prepared statement",
            "get_result()" to "mysqli get result set",
            "fetch_assoc()" to "mysqli fetch associative row",
            "fetch_all(MYSQLI_ASSOC)" to "mysqli fetch all rows",
            "fetchAll(PDO::FETCH_ASSOC)" to "PDO fetch all rows",
            "fetch(PDO::FETCH_ASSOC)" to "PDO fetch single row",
            "close()" to "Close statement/connection",
            "set_charset(\"utf8mb4\")" to "Set UTF-8 charset",
            "connect_error" to "mysqli connection error",
            "error" to "Last error message",
            "num_rows" to "Number of rows (mysqli)",
            "affected_rows" to "Rows modified",
            "insert_id" to "Last auto-increment ID",
            "rowCount()" to "PDO affected rows",
            "lastInsertId()" to "PDO last insert ID",
            "begin_transaction()" to "Start transaction",
            "commit()" to "Commit transaction",
            "rollback()" to "Rollback transaction",
            "buffer()" to "finfo detect MIME from bytes",
            "file()" to "finfo detect MIME from path"
        )

        val pdoConstants = listOf(
            "FETCH_ASSOC" to "Associative array rows",
            "FETCH_OBJ" to "Object rows",
            "FETCH_NUM" to "Numeric indexed rows",
            "ATTR_ERRMODE" to "Error reporting mode",
            "ERRMODE_EXCEPTION" to "Throw exceptions on SQL error",
            "ATTR_DEFAULT_FETCH_MODE" to "Default fetch style",
            "ATTR_EMULATE_PREPARES" to "Real prepared statements",
            "PARAM_INT" to "Integer parameter",
            "PARAM_STR" to "String parameter",
            "PARAM_LOB" to "Large object / BLOB"
        )

        val phpSnippets = listOf(
            "echo " to "Output text/HTML", "print " to "Output string",
            "function name() {}" to "Define function", "class Name {}" to "Define class",
            "return " to "Return value", "global " to "Import global variable",
            "if () {}" to "If condition", "elseif () {}" to "Else if", "else {}" to "Else",
            "foreach (\$items as \$item) {}" to "Foreach loop",
            "while (\$row = \$result->fetch_assoc()) {}" to "mysqli fetch loop",
            "for (\$i = 0; \$i < count(); \$i++) {}" to "For loop",
            "switch () {}" to "Switch", "try {\n  \n} catch (Exception \$e) {\n  \n}" to "Try/catch",
            "require_once \"\";" to "Require PHP file once", "require \"\";" to "Require PHP file",
            "include_once \"\";" to "Include once", "include \"\";" to "Include PHP file",
            "new mysqli(\$host, \$username, \$password, \$dbname)" to "MySQLi connection",
            "new PDO(\$dsn, \$username, \$password)" to "PDO connection",
            "new finfo(FILEINFO_MIME_TYPE)" to "Detect MIME type",
            "header(\"Location: \");" to "HTTP redirect",
            "header(\"Content-Type: application/json; charset=utf-8\");" to "JSON response header",
            "header(\"Access-Control-Allow-Origin: *\");" to "CORS header",
            "http_response_code(200)" to "Set HTTP status code",
            "session_start();" to "Start PHP session", "session_destroy();" to "Destroy session",
            "setcookie(\"\", \"\", time() + 3600, \"/\");" to "Set cookie",
            "json_encode(, JSON_UNESCAPED_UNICODE)" to "Encode JSON (Arabic-safe)",
            "json_decode(, true)" to "Decode JSON to array",
            "file_get_contents(\"php://input\")" to "Read raw request body",
            "file_put_contents(\"\", )" to "Write file contents",
            "file_exists(\"\")" to "Check if file exists",
            "move_uploaded_file(, )" to "Save uploaded file",
            // v4.2.1 additions for everyday student PHP APIs
            "filter_var(, FILTER_VALIDATE_INT)" to "Validate integer",
            "filter_var(, FILTER_VALIDATE_EMAIL)" to "Validate email",
            "filter_var(, FILTER_SANITIZE_NUMBER_INT)" to "Keep digits only",
            "password_hash(, PASSWORD_DEFAULT)" to "Hash password securely",
            "password_verify(, )" to "Verify password hash",
            "preg_match(\"\", )" to "Regex match",
            "preg_replace(\"\", \"\", )" to "Regex replace",
            "strtolower(trim())" to "Normalize text input",
            "htmlspecialchars(, ENT_QUOTES, \"UTF-8\")" to "Escape HTML output",
            "is_string() ?  : \"\"" to "Safe string fallback",
            "is_int() ?  : 0" to "Safe integer fallback",
            "\$_SESSION[''] = " to "Store session value",
            "throw new Exception(\"\")" to "Throw exception",
            "error_log()" to "Write to PHP error log",
            "mb_strlen(, \"UTF-8\")" to "Arabic-safe string length",
            "date(\"Y-m-d H:i:s\")" to "Current date-time",
            "time()" to "Current Unix timestamp",
            "rand(1, 100)" to "Random integer",
            "array_values()" to "Re-index array values",
            "in_array(, , true)" to "Strict in-array check",
            "json_last_error_msg()" to "Last JSON error message",
            "http_response_code(404)" to "404 status",
            "http_response_code(500)" to "500 status",
            "base64_encode()" to "Base64 encode", "base64_decode()" to "Base64 decode",
            "htmlspecialchars(, ENT_QUOTES, 'UTF-8')" to "Prevent XSS output",
            "strip_tags()" to "Remove HTML tags", "filter_var(, FILTER_VALIDATE_EMAIL)" to "Validate input",
            "password_hash(, PASSWORD_DEFAULT)" to "Hash password securely",
            "password_verify(, )" to "Verify password hash",
            "isset()" to "Check variable set & non-null", "empty()" to "Check empty value",
            "is_array()" to "Check if array", "is_numeric()" to "Check if numeric",
            "count()" to "Count array elements", "in_array(, )" to "Search array value",
            "array_push(, )" to "Append to array", "array_merge(, )" to "Merge arrays",
            "array_keys()" to "Array keys", "array_values()" to "Array values",
            "trim()" to "Trim whitespace", "strlen()" to "String length",
            "substr(, 0, )" to "Substring", "strpos(, )" to "Find substring",
            "str_replace(, , )" to "Replace in string", "strtolower()" to "Lowercase",
            "strtoupper()" to "Uppercase", "explode(\",\", )" to "Split string to array",
            "implode(\",\", )" to "Join array to string",
            "preg_match(\"//\", )" to "Regex match", "preg_replace(\"//\", \"\", )" to "Regex replace",
            "date(\"Y-m-d H:i:s\")" to "Formatted date/time", "time()" to "Unix timestamp",
            "uniqid()" to "Unique ID", "md5()" to "MD5 hash", "sha1()" to "SHA1 hash",
            "var_dump()" to "Debug variable dump", "print_r()" to "Readable print",
            "die(\"\");" to "Stop script with message", "exit;" to "Terminate script",
            "mysqli_connect()" to "Procedural mysqli connect",
            "mysqli_real_escape_string()" to "Escape SQL string",
            "FILEINFO_MIME_TYPE" to "finfo MIME flag",
            "JSON_PRETTY_PRINT" to "Pretty JSON flag", "JSON_UNESCAPED_UNICODE" to "Preserve Arabic JSON",
            "true" to "Boolean true", "false" to "Boolean false", "null" to "Null value"
        )

        val sqlKeywords = listOf(
            "SELECT" to "Query rows", "SELECT *" to "Select all columns", "DISTINCT" to "Unique rows",
            "FROM" to "Source table", "WHERE" to "Filter rows", "AND" to "Logical AND", "OR" to "Logical OR",
            "NOT" to "Negation", "IN" to "Match set", "LIKE" to "Pattern match", "BETWEEN" to "Range filter",
            "IS NULL" to "Check null", "IS NOT NULL" to "Check not null",
            "INSERT INTO" to "Insert new rows", "VALUES" to "Row values",
            "UPDATE" to "Update existing rows", "SET" to "Assign column values",
            "DELETE FROM" to "Delete rows", "CREATE DATABASE" to "Create database",
            "CREATE TABLE" to "Create table", "IF NOT EXISTS" to "Safe create",
            "DROP TABLE" to "Delete table", "ALTER TABLE" to "Modify table schema",
            "ADD COLUMN" to "Add new column", "MODIFY COLUMN" to "Change column type",
            "USE" to "Switch database", "SHOW TABLES;" to "List tables", "DESCRIBE" to "Show table columns",
            "PRIMARY KEY" to "Primary key constraint", "FOREIGN KEY" to "Foreign key constraint",
            "REFERENCES" to "Referenced table/col", "AUTO_INCREMENT" to "Auto-numbering",
            "UNIQUE" to "Unique constraint", "NOT NULL" to "Disallow null", "DEFAULT" to "Default value",
            "ORDER BY" to "Sort results", "ASC" to "Ascending", "DESC" to "Descending",
            "GROUP BY" to "Aggregate grouping", "HAVING" to "Filter groups",
            "LIMIT" to "Limit row count", "OFFSET" to "Skip rows",
            "INNER JOIN" to "Matching rows join", "LEFT JOIN" to "Left outer join",
            "RIGHT JOIN" to "Right outer join", "ON" to "Join condition", "UNION" to "Combine queries",
            "AS" to "Alias name", "INT" to "Integer", "BIGINT" to "Large integer",
            "VARCHAR(150)" to "Variable string", "TEXT" to "Long text",
            "LONGBLOB" to "Binary large object (images)", "DECIMAL(10,2)" to "Exact decimal",
            "FLOAT" to "Floating number", "BOOLEAN" to "True/false",
            "DATE" to "Date YYYY-MM-DD", "DATETIME" to "Date & time", "TIMESTAMP" to "Timestamp",
            "CURRENT_TIMESTAMP" to "Now timestamp", "CHARACTER SET utf8mb4" to "Arabic/Emoji UTF-8",
            "COLLATE utf8mb4_unicode_ci" to "Case-insensitive Arabic collation",
            "COUNT(*)" to "Count rows", "SUM()" to "Sum column", "AVG()" to "Average",
            "MIN()" to "Minimum", "MAX()" to "Maximum", "NOW()" to "Current datetime"
        )
    }
}

private class LineSpanEmitter(
    private val lineIdx: Int,
    private val lineLen: Int,
    private val spans: MappedSpans.Builder
) {
    private var cursor = 0

    fun emit(start: Int, end: Int, colorId: Int, bold: Boolean = false, italic: Boolean = false) {
        if (lineLen <= 0) return
        val s = start.coerceIn(0, lineLen)
        val e = end.coerceIn(s, lineLen)
        if (e <= s || s < cursor) return
        if (s > cursor) {
            spans.addIfNeeded(lineIdx, cursor, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
        }
        spans.addIfNeeded(lineIdx, s, TextStyle.makeStyle(colorId, 0, bold, italic, false))
        cursor = e
    }

    fun finish() {
        if (lineLen == 0) {
            spans.addIfNeeded(lineIdx, 0, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
        } else if (cursor < lineLen) {
            spans.addIfNeeded(lineIdx, cursor, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
        }
    }
}

private class WebAnalyzeManager(
    private val extensionProvider: () -> String
) : SimpleAnalyzeManager<Unit>() {

    private enum class EmbedMode { NONE, STYLE, SCRIPT }

    private val jsControlKw = setOf(
        "if", "else", "for", "while", "do", "switch", "case", "break", "continue", "return",
        "try", "catch", "finally", "throw", "import", "export", "from", "default", "async", "await", "yield"
    )
    private val jsKw = setOf(
        "const", "let", "var", "function", "class", "extends", "new", "this", "super", "typeof",
        "instanceof", "in", "of", "delete", "void", "true", "false", "null", "undefined", "static", "get", "set"
    )
    private val phpControlKw = setOf(
        "if", "else", "elseif", "for", "foreach", "while", "do", "switch", "case", "break", "continue",
        "return", "try", "catch", "finally", "throw", "require", "require_once", "include", "include_once",
        "die", "exit", "use", "namespace"
    )
    private val phpKw = setOf(
        "function", "class", "interface", "trait", "extends", "implements", "public", "private",
        "protected", "static", "final", "abstract", "new", "global", "echo", "print", "isset",
        "empty", "unset", "array", "as", "and", "or", "xor", "true", "false", "null", "const", "self", "parent"
    )
    private val sqlKwRegex = Regex(
        """\b(SELECT|DISTINCT|FROM|WHERE|AND|OR|NOT|IN|LIKE|BETWEEN|IS|NULL|INSERT|INTO|VALUES|UPDATE|SET|DELETE|CREATE|DATABASE|TABLE|IF|EXISTS|DROP|ALTER|ADD|COLUMN|MODIFY|USE|SHOW|TABLES|DESCRIBE|PRIMARY|KEY|FOREIGN|REFERENCES|AUTO_INCREMENT|UNIQUE|DEFAULT|ORDER|BY|ASC|DESC|GROUP|HAVING|LIMIT|OFFSET|INNER|LEFT|RIGHT|OUTER|JOIN|ON|UNION|AS|INT|BIGINT|VARCHAR|TEXT|LONGBLOB|BLOB|DECIMAL|FLOAT|DOUBLE|BOOLEAN|DATE|DATETIME|TIMESTAMP|CURRENT_TIMESTAMP|CHARACTER|COLLATE|utf8mb4|utf8mb4_unicode_ci)\b""",
        RegexOption.IGNORE_CASE
    )
    private val cssGroupAtRules = setOf("@media", "@supports", "@keyframes", "@-webkit-keyframes", "@layer", "@container", "@scope", "@document")

    private fun isIdentStart(ch: Char) = ch.isLetter() || ch == '_' || ch == '$'
    private fun isIdentPart(ch: Char) = ch.isLetterOrDigit() || ch == '_' || ch == '$'
    private fun isCssIdentPart(ch: Char) = ch.isLetterOrDigit() || ch == '_' || ch == '-'

    override fun analyze(text: StringBuilder, delegate: Delegate<Unit>): Styles {
        val ext = extensionProvider().lowercase()
        val content = text.toString()
        val lines = content.split("\n")
        val styles = Styles()
        val spans = MappedSpans.Builder(lines.size.coerceAtLeast(1))
        val blocks = ArrayList<CodeBlock>()
        val braceStack = ArrayDeque<Pair<Int, Int>>()

        var inBlockComment = false
        var inHtmlComment = false
        var inPhp = (ext == "php" && !content.contains("<?"))
        var embedMode = EmbedMode.NONE
        var inStringChar = '\u0000'

        val cssBlockIsDecl = ArrayDeque<Boolean>()
        var cssPendingGroupBlock = false
        var cssInValue = false

        for (lineIdx in lines.indices) {
            if (delegate.isCancelled) return styles
            val line = lines[lineIdx]
            val emitter = LineSpanEmitter(lineIdx, line.length, spans)

            if (line.isEmpty()) {
                emitter.finish()
                continue
            }

            when (ext) {
                "css" -> {
                    val state = CssState(inBlockComment, inStringChar, cssBlockIsDecl, cssPendingGroupBlock, cssInValue)
                    lexCssRange(line, 0, line.length, emitter, state, braceStack, lineIdx, blocks)
                    inBlockComment = state.inBlockComment
                    inStringChar = state.inStringChar
                    cssPendingGroupBlock = state.pendingGroupBlock
                    cssInValue = state.inValue
                }
                "json" -> lexJsonLine(line, emitter, braceStack, lineIdx, blocks)
                "sql" -> {
                    inBlockComment = lexSqlLine(line, emitter, inBlockComment)
                }
                "js", "mjs", "ts" -> {
                    val st = CodeState(inBlockComment, inStringChar)
                    lexJsRange(line, 0, line.length, emitter, st, braceStack, lineIdx, blocks)
                    inBlockComment = st.inBlockComment
                    inStringChar = st.inStringChar
                }
                "php" -> {
                    var pos = 0
                    val len = line.length
                    while (pos < len) {
                        if (inPhp) {
                            val st = CodeState(inBlockComment, inStringChar)
                            val phpEnd = lexPhpRange(line, pos, len, emitter, st, braceStack, lineIdx, blocks)
                            inBlockComment = st.inBlockComment
                            inStringChar = st.inStringChar
                            if (phpEnd < len) {
                                emitter.emit(phpEnd, phpEnd + 2, EditorColorScheme.HTML_TAG, bold = true)
                                pos = phpEnd + 2
                                inPhp = false
                                inBlockComment = false
                                inStringChar = '\u0000'
                            } else {
                                pos = len
                            }
                        } else {
                            val openIdx = findPhpOpen(line, pos)
                            val chunkEnd = if (openIdx >= 0) openIdx else len
                            if (chunkEnd > pos) {
                                val htmlSt = HtmlState(inHtmlComment, embedMode, inBlockComment, inStringChar, cssBlockIsDecl, cssPendingGroupBlock, cssInValue)
                                lexHtmlMixedRange(line, pos, chunkEnd, emitter, htmlSt, braceStack, lineIdx, blocks)
                                inHtmlComment = htmlSt.inHtmlComment
                                embedMode = htmlSt.embedMode
                                inBlockComment = htmlSt.inBlockComment
                                inStringChar = htmlSt.inStringChar
                                cssPendingGroupBlock = htmlSt.cssPendingGroupBlock
                                cssInValue = htmlSt.cssInValue
                            }
                            if (openIdx >= 0) {
                                val tagLen = when {
                                    line.startsWith("<?php", openIdx, ignoreCase = true) -> 5
                                    line.startsWith("<?=", openIdx) -> 3
                                    else -> 2
                                }
                                emitter.emit(openIdx, openIdx + tagLen, EditorColorScheme.HTML_TAG, bold = true)
                                pos = openIdx + tagLen
                                inPhp = true
                                inBlockComment = false
                                inStringChar = '\u0000'
                            } else {
                                pos = len
                            }
                        }
                    }
                }
                else -> {
                    val htmlSt = HtmlState(inHtmlComment, embedMode, inBlockComment, inStringChar, cssBlockIsDecl, cssPendingGroupBlock, cssInValue)
                    lexHtmlMixedRange(line, 0, line.length, emitter, htmlSt, braceStack, lineIdx, blocks)
                    inHtmlComment = htmlSt.inHtmlComment
                    embedMode = htmlSt.embedMode
                    inBlockComment = htmlSt.inBlockComment
                    inStringChar = htmlSt.inStringChar
                    cssPendingGroupBlock = htmlSt.cssPendingGroupBlock
                    cssInValue = htmlSt.cssInValue
                }
            }

            emitter.finish()
        }

        spans.determine((lines.size - 1).coerceAtLeast(0))
        spans.addNormalIfNull()
        styles.spans = spans.build()
        styles.blocks = blocks
        return styles
    }

    private class CodeState(var inBlockComment: Boolean, var inStringChar: Char)

    private class CssState(
        var inBlockComment: Boolean,
        var inStringChar: Char,
        val blockIsDecl: ArrayDeque<Boolean>,
        var pendingGroupBlock: Boolean,
        var inValue: Boolean
    )

    private class HtmlState(
        var inHtmlComment: Boolean,
        var embedMode: EmbedMode,
        var inBlockComment: Boolean,
        var inStringChar: Char,
        val cssBlockIsDecl: ArrayDeque<Boolean>,
        var cssPendingGroupBlock: Boolean,
        var cssInValue: Boolean
    )

    private fun recordBrace(ch: Char, lineIdx: Int, col: Int, stack: ArrayDeque<Pair<Int, Int>>, blocks: MutableList<CodeBlock>) {
        if (ch == '{') {
            stack.addLast(lineIdx to col)
        } else if (ch == '}' && stack.isNotEmpty()) {
            val (sl, sc) = stack.removeLast()
            if (lineIdx > sl) {
                val cb = CodeBlock()
                cb.startLine = sl
                cb.startColumn = sc
                cb.endLine = lineIdx
                cb.endColumn = col
                blocks.add(cb)
            }
        }
    }

    private fun lexCssRange(
        line: String,
        start: Int,
        end: Int,
        emitter: LineSpanEmitter,
        state: CssState,
        braceStack: ArrayDeque<Pair<Int, Int>>,
        lineIdx: Int,
        blocks: MutableList<CodeBlock>
    ) {
        var i = start
        while (i < end) {
            if (state.inBlockComment) {
                val closeIdx = line.indexOf("*/", i)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                    state.inBlockComment = false
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return
                }
                continue
            }

            if (state.inStringChar != '\u0000') {
                val q = state.inStringChar
                val s = i
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) {
                        i += 2
                        continue
                    }
                    if (line[i] == q) {
                        i++
                        state.inStringChar = '\u0000'
                        break
                    }
                    i++
                }
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }

            val ch = line[i]
            val insideDecl = state.blockIsDecl.lastOrNull() == true

            if (ch == '/' && i + 1 < end && line[i + 1] == '*') {
                val closeIdx = line.indexOf("*/", i + 2)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    state.inBlockComment = true
                    return
                }
                continue
            }

            if (ch == '"' || ch == '\'') {
                val s = i
                i++
                var closed = false
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) {
                        i += 2
                        continue
                    }
                    if (line[i] == ch) {
                        i++
                        closed = true
                        break
                    }
                    i++
                }
                if (!closed) state.inStringChar = ch
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }

            if (ch == '{') {
                recordBrace('{', lineIdx, i, braceStack, blocks)
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                state.blockIsDecl.addLast(!state.pendingGroupBlock)
                state.pendingGroupBlock = false
                state.inValue = false
                i++
                continue
            }
            if (ch == '}') {
                recordBrace('}', lineIdx, i, braceStack, blocks)
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                if (state.blockIsDecl.isNotEmpty()) state.blockIsDecl.removeLast()
                state.inValue = false
                i++
                continue
            }
            if (ch == ';') {
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                state.inValue = false
                state.pendingGroupBlock = false
                i++
                continue
            }

            if (insideDecl) {
                if (ch == ':') {
                    emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                    state.inValue = true
                    i++
                    continue
                }
                if (!state.inValue) {
                    if (ch == '-' && i + 1 < end && line[i + 1] == '-') {
                        val s = i
                        i += 2
                        while (i < end && isCssIdentPart(line[i])) i++
                        emitter.emit(s, i, EditorColorScheme.IDENTIFIER_VAR)
                        continue
                    }
                    if (ch.isLetter() || ch == '-') {
                        val s = i
                        while (i < end && isCssIdentPart(line[i])) i++
                        emitter.emit(s, i, EditorColorScheme.IDENTIFIER_NAME)
                        continue
                    }
                } else {
                    if (ch == '!') {
                        val s = i
                        i++
                        while (i < end && line[i].isLetter()) i++
                        val word = line.substring(s, i)
                        if (word.equals("!important", ignoreCase = true)) {
                            emitter.emit(s, i, EditorColorScheme.ANNOTATION, bold = true)
                        } else {
                            emitter.emit(s, i, EditorColorScheme.OPERATOR)
                        }
                        continue
                    }
                    if (ch == '#' && i + 1 < end && line[i + 1].isLetterOrDigit()) {
                        val s = i
                        i++
                        while (i < end && line[i].isLetterOrDigit()) i++
                        emitter.emit(s, i, EditorColorScheme.LITERAL, bold = true)
                        continue
                    }
                    if (ch.isDigit() || (ch == '-' && i + 1 < end && line[i + 1].isDigit()) || (ch == '.' && i + 1 < end && line[i + 1].isDigit())) {
                        val s = i
                        i++
                        while (i < end && (line[i].isDigit() || line[i] == '.')) i++
                        while (i < end && (line[i].isLetter() || line[i] == '%')) i++
                        emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                        continue
                    }
                    if (ch == '-' && i + 1 < end && line[i + 1] == '-') {
                        val s = i
                        i += 2
                        while (i < end && isCssIdentPart(line[i])) i++
                        emitter.emit(s, i, EditorColorScheme.IDENTIFIER_VAR)
                        continue
                    }
                    if (ch.isLetter() || ch == '_') {
                        val s = i
                        while (i < end && isCssIdentPart(line[i])) i++
                        var peek = i
                        while (peek < end && line[peek] == ' ') peek++
                        if (peek < end && line[peek] == '(') {
                            emitter.emit(s, i, EditorColorScheme.FUNCTION_NAME)
                        } else {
                            emitter.emit(s, i, EditorColorScheme.LITERAL)
                        }
                        continue
                    }
                }
                i++
                continue
            }

            if (ch == '@') {
                val s = i
                i++
                while (i < end && isCssIdentPart(line[i])) i++
                val word = line.substring(s, i).lowercase()
                if (word in cssGroupAtRules) state.pendingGroupBlock = true
                emitter.emit(s, i, EditorColorScheme.ANNOTATION, bold = true)
                continue
            }
            if (ch == '.') {
                val s = i
                i++
                while (i < end && isCssIdentPart(line[i])) i++
                if (i > s + 1) {
                    emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_NAME)
                } else {
                    emitter.emit(s, i, EditorColorScheme.OPERATOR)
                }
                continue
            }
            if (ch == '#') {
                val s = i
                i++
                while (i < end && isCssIdentPart(line[i])) i++
                if (i > s + 1) {
                    emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_NAME, bold = true)
                } else {
                    emitter.emit(s, i, EditorColorScheme.OPERATOR)
                }
                continue
            }
            if (ch == ':') {
                val s = i
                i++
                if (i < end && line[i] == ':') i++
                while (i < end && isCssIdentPart(line[i])) i++
                if (i > s + 1 && line[i - 1] != ':') {
                    emitter.emit(s, i, EditorColorScheme.FUNCTION_NAME)
                } else {
                    emitter.emit(s, i, EditorColorScheme.OPERATOR)
                }
                continue
            }
            if (ch == '*') {
                emitter.emit(i, i + 1, EditorColorScheme.ATTRIBUTE_NAME)
                i++
                continue
            }
            if (ch.isLetter() || ch == '_') {
                val s = i
                while (i < end && isCssIdentPart(line[i])) i++
                val prevNonSpace = (s - 1 downTo start).firstOrNull { line[it] != ' ' && line[it] != '\t' }?.let { line[it] }
                if (prevNonSpace == '(') {
                    emitter.emit(s, i, EditorColorScheme.IDENTIFIER_NAME)
                } else {
                    emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_NAME)
                }
                continue
            }
            if (ch.isDigit()) {
                val s = i
                while (i < end && (line[i].isDigit() || line[i] == '.' || line[i].isLetter() || line[i] == '%')) i++
                emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                continue
            }
            i++
        }
    }

    private fun lexHtmlMixedRange(
        line: String,
        start: Int,
        end: Int,
        emitter: LineSpanEmitter,
        st: HtmlState,
        braceStack: ArrayDeque<Pair<Int, Int>>,
        lineIdx: Int,
        blocks: MutableList<CodeBlock>
    ) {
        var i = start
        while (i < end) {
            if (st.embedMode == EmbedMode.STYLE) {
                val closeTag = line.indexOf("</style", i, ignoreCase = true)
                if (closeTag in i until end) {
                    val cssSt = CssState(st.inBlockComment, st.inStringChar, st.cssBlockIsDecl, st.cssPendingGroupBlock, st.cssInValue)
                    lexCssRange(line, i, closeTag, emitter, cssSt, braceStack, lineIdx, blocks)
                    st.inBlockComment = false
                    st.inStringChar = '\u0000'
                    st.cssPendingGroupBlock = false
                    st.cssInValue = false
                    st.cssBlockIsDecl.clear()
                    st.embedMode = EmbedMode.NONE
                    i = closeTag
                    continue
                } else {
                    val cssSt = CssState(st.inBlockComment, st.inStringChar, st.cssBlockIsDecl, st.cssPendingGroupBlock, st.cssInValue)
                    lexCssRange(line, i, end, emitter, cssSt, braceStack, lineIdx, blocks)
                    st.inBlockComment = cssSt.inBlockComment
                    st.inStringChar = cssSt.inStringChar
                    st.cssPendingGroupBlock = cssSt.pendingGroupBlock
                    st.cssInValue = cssSt.inValue
                    return
                }
            }

            if (st.embedMode == EmbedMode.SCRIPT) {
                val closeTag = line.indexOf("</script", i, ignoreCase = true)
                if (closeTag in i until end) {
                    val jsSt = CodeState(st.inBlockComment, st.inStringChar)
                    lexJsRange(line, i, closeTag, emitter, jsSt, braceStack, lineIdx, blocks)
                    st.inBlockComment = false
                    st.inStringChar = '\u0000'
                    st.embedMode = EmbedMode.NONE
                    i = closeTag
                    continue
                } else {
                    val jsSt = CodeState(st.inBlockComment, st.inStringChar)
                    lexJsRange(line, i, end, emitter, jsSt, braceStack, lineIdx, blocks)
                    st.inBlockComment = jsSt.inBlockComment
                    st.inStringChar = jsSt.inStringChar
                    return
                }
            }

            if (st.inHtmlComment) {
                val closeIdx = line.indexOf("-->", i)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 3, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 3
                    st.inHtmlComment = false
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return
                }
                continue
            }

            if (line.startsWith("<!--", i)) {
                val closeIdx = line.indexOf("-->", i + 4)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 3, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 3
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    st.inHtmlComment = true
                    return
                }
                continue
            }

            if (line[i] == '<') {
                if (line.startsWith("<!", i)) {
                    val gt = line.indexOf('>', i)
                    val tokEnd = if (gt in i until end) gt + 1 else end
                    emitter.emit(i, tokEnd, EditorColorScheme.KEYWORD, bold = true)
                    i = tokEnd
                    continue
                }
                val isClose = i + 1 < end && line[i + 1] == '/'
                val nameStart = if (isClose) i + 2 else i + 1
                if (nameStart < end && line[nameStart].isLetter()) {
                    var j = nameStart
                    while (j < end && (line[j].isLetterOrDigit() || line[j] == '-' || line[j] == ':')) j++
                    val tagName = line.substring(nameStart, j).lowercase()
                    emitter.emit(i, j, EditorColorScheme.HTML_TAG)
                    i = j

                    while (i < end) {
                        val c = line[i]
                        if (c == '>') {
                            emitter.emit(i, i + 1, EditorColorScheme.HTML_TAG)
                            i++
                            if (!isClose && tagName == "style") {
                                st.embedMode = EmbedMode.STYLE
                                st.inBlockComment = false
                                st.inStringChar = '\u0000'
                                st.cssBlockIsDecl.clear()
                                st.cssInValue = false
                                st.cssPendingGroupBlock = false
                            } else if (!isClose && tagName == "script") {
                                st.embedMode = EmbedMode.SCRIPT
                                st.inBlockComment = false
                                st.inStringChar = '\u0000'
                            }
                            break
                        }
                        if (c == '/' && i + 1 < end && line[i + 1] == '>') {
                            emitter.emit(i, i + 2, EditorColorScheme.HTML_TAG)
                            i += 2
                            break
                        }
                        if (c == '"' || c == '\'') {
                            val s = i
                            i++
                            while (i < end) {
                                if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                                if (line[i] == c) { i++; break }
                                i++
                            }
                            emitter.emit(s, i, EditorColorScheme.LITERAL)
                            continue
                        }
                        if (c.isLetter() || c == '_' || c == ':') {
                            val s = i
                            while (i < end && (line[i].isLetterOrDigit() || line[i] == '-' || line[i] == '_' || line[i] == ':')) i++
                            emitter.emit(s, i, EditorColorScheme.IDENTIFIER_NAME)
                            continue
                        }
                        i++
                    }
                    continue
                }
            }
            i++
        }
    }

    private fun lexJsRange(
        line: String,
        start: Int,
        end: Int,
        emitter: LineSpanEmitter,
        st: CodeState,
        braceStack: ArrayDeque<Pair<Int, Int>>,
        lineIdx: Int,
        blocks: MutableList<CodeBlock>
    ) {
        var i = start
        while (i < end) {
            if (st.inBlockComment) {
                val closeIdx = line.indexOf("*/", i)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                    st.inBlockComment = false
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return
                }
                continue
            }
            if (st.inStringChar != '\u0000') {
                val q = st.inStringChar
                val s = i
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == q) { i++; st.inStringChar = '\u0000'; break }
                    i++
                }
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }
            val ch = line[i]
            if (ch == '/' && i + 1 < end && line[i + 1] == '/') {
                emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                return
            }
            if (ch == '/' && i + 1 < end && line[i + 1] == '*') {
                val closeIdx = line.indexOf("*/", i + 2)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    st.inBlockComment = true
                    return
                }
                continue
            }
            if (ch == '"' || ch == '\'' || ch == '`') {
                val s = i
                i++
                var closed = false
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == ch) { i++; closed = true; break }
                    i++
                }
                if (!closed && ch == '`') st.inStringChar = ch
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }
            if (ch == '{' || ch == '}') {
                recordBrace(ch, lineIdx, i, braceStack, blocks)
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                i++
                continue
            }
            if (ch.isDigit()) {
                val s = i
                while (i < end && (line[i].isLetterOrDigit() || line[i] == '.' || line[i] == '_')) i++
                emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                continue
            }
            if (isIdentStart(ch)) {
                val s = i
                while (i < end && isIdentPart(line[i])) i++
                val word = line.substring(s, i)
                var peek = i
                while (peek < end && line[peek] == ' ') peek++
                when {
                    word in jsControlKw -> emitter.emit(s, i, EditorColorScheme.ANNOTATION)
                    word in jsKw -> emitter.emit(s, i, EditorColorScheme.KEYWORD)
                    peek < end && line[peek] == '(' -> emitter.emit(s, i, EditorColorScheme.FUNCTION_NAME)
                    else -> if (s > start && line[s - 1] == '.') emitter.emit(s, i, EditorColorScheme.IDENTIFIER_NAME)
                }
                continue
            }
            i++
        }
    }

    private fun lexPhpRange(
        line: String,
        start: Int,
        end: Int,
        emitter: LineSpanEmitter,
        st: CodeState,
        braceStack: ArrayDeque<Pair<Int, Int>>,
        lineIdx: Int,
        blocks: MutableList<CodeBlock>
    ): Int {
        var i = start
        while (i < end) {
            if (st.inBlockComment) {
                val closeIdx = line.indexOf("*/", i)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                    st.inBlockComment = false
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return end
                }
                continue
            }
            if (st.inStringChar != '\u0000') {
                val q = st.inStringChar
                val s = i
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == q) { i++; st.inStringChar = '\u0000'; break }
                    i++
                }
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }
            val ch = line[i]
            if (ch == '?' && i + 1 < end && line[i + 1] == '>') return i
            if ((ch == '/' && i + 1 < end && line[i + 1] == '/') || ch == '#') {
                val phpEnd = line.indexOf("?>", i + 1).takeIf { it in (i + 1) until end } ?: -1
                val commentEnd = if (phpEnd >= 0) phpEnd else end
                emitter.emit(i, commentEnd, EditorColorScheme.COMMENT, italic = true)
                return commentEnd
            }
            if (ch == '/' && i + 1 < end && line[i + 1] == '*') {
                val closeIdx = line.indexOf("*/", i + 2)
                if (closeIdx in i until end) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    st.inBlockComment = true
                    return end
                }
                continue
            }
            if (ch == '"' || ch == '\'') {
                val s = i
                i++
                var closed = false
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == ch) { i++; closed = true; break }
                    i++
                }
                if (!closed) st.inStringChar = ch
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }
            if (ch == '{' || ch == '}') {
                recordBrace(ch, lineIdx, i, braceStack, blocks)
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                i++
                continue
            }
            if (ch == '$') {
                val s = i
                i++
                while (i < end && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                if (i > s + 1) emitter.emit(s, i, EditorColorScheme.IDENTIFIER_VAR)
                continue
            }
            if (ch.isDigit()) {
                val s = i
                while (i < end && (line[i].isLetterOrDigit() || line[i] == '.')) i++
                emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                continue
            }
            if (ch.isLetter() || ch == '_') {
                val s = i
                while (i < end && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                val word = line.substring(s, i)
                val low = word.lowercase()
                var peek = i
                while (peek < end && line[peek] == ' ') peek++
                when {
                    low in phpControlKw -> emitter.emit(s, i, EditorColorScheme.ANNOTATION)
                    low in phpKw -> emitter.emit(s, i, EditorColorScheme.KEYWORD)
                    peek < end && line[peek] == '(' -> emitter.emit(s, i, EditorColorScheme.FUNCTION_NAME)
                    s > start + 1 && line[s - 2] == '-' && line[s - 1] == '>' -> emitter.emit(s, i, EditorColorScheme.IDENTIFIER_NAME)
                }
                continue
            }
            i++
        }
        return end
    }

    private fun lexJsonLine(
        line: String,
        emitter: LineSpanEmitter,
        braceStack: ArrayDeque<Pair<Int, Int>>,
        lineIdx: Int,
        blocks: MutableList<CodeBlock>
    ) {
        var i = 0
        val end = line.length
        while (i < end) {
            val ch = line[i]
            if (ch == '{' || ch == '}') {
                recordBrace(ch, lineIdx, i, braceStack, blocks)
                emitter.emit(i, i + 1, EditorColorScheme.OPERATOR)
                i++
                continue
            }
            if (ch == '"') {
                val s = i
                i++
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == '"') { i++; break }
                    i++
                }
                var peek = i
                while (peek < end && line[peek] == ' ') peek++
                val isKey = peek < end && line[peek] == ':'
                emitter.emit(s, i, if (isKey) EditorColorScheme.IDENTIFIER_NAME else EditorColorScheme.LITERAL)
                continue
            }
            if (ch.isDigit() || (ch == '-' && i + 1 < end && line[i + 1].isDigit())) {
                val s = i
                i++
                while (i < end && (line[i].isDigit() || line[i] == '.' || line[i] == 'e' || line[i] == 'E' || line[i] == '+' || line[i] == '-')) i++
                emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                continue
            }
            if (ch.isLetter()) {
                val s = i
                while (i < end && line[i].isLetter()) i++
                val w = line.substring(s, i)
                if (w == "true" || w == "false" || w == "null") {
                    emitter.emit(s, i, EditorColorScheme.KEYWORD)
                }
                continue
            }
            i++
        }
    }

    private fun lexSqlLine(line: String, emitter: LineSpanEmitter, startInBlockComment: Boolean): Boolean {
        var inBlockComment = startInBlockComment
        var i = 0
        val end = line.length
        while (i < end) {
            if (inBlockComment) {
                val closeIdx = line.indexOf("*/", i)
                if (closeIdx >= 0) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                    inBlockComment = false
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return true
                }
                continue
            }
            val ch = line[i]
            if ((ch == '-' && i + 1 < end && line[i + 1] == '-') || ch == '#') {
                emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                return false
            }
            if (ch == '/' && i + 1 < end && line[i + 1] == '*') {
                val closeIdx = line.indexOf("*/", i + 2)
                if (closeIdx >= 0) {
                    emitter.emit(i, closeIdx + 2, EditorColorScheme.COMMENT, italic = true)
                    i = closeIdx + 2
                } else {
                    emitter.emit(i, end, EditorColorScheme.COMMENT, italic = true)
                    return true
                }
                continue
            }
            if (ch == '\'' || ch == '"') {
                val s = i
                i++
                while (i < end) {
                    if (line[i] == '\\' && i + 1 < end) { i += 2; continue }
                    if (line[i] == ch) { i++; break }
                    i++
                }
                emitter.emit(s, i, EditorColorScheme.LITERAL)
                continue
            }
            if (ch.isDigit()) {
                val s = i
                while (i < end && (line[i].isDigit() || line[i] == '.')) i++
                emitter.emit(s, i, EditorColorScheme.ATTRIBUTE_VALUE)
                continue
            }
            if (ch.isLetter() || ch == '_') {
                val s = i
                while (i < end && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                val word = line.substring(s, i)
                var peek = i
                while (peek < end && line[peek] == ' ') peek++
                when {
                    sqlKwRegex.matches(word) -> emitter.emit(s, i, EditorColorScheme.KEYWORD, bold = true)
                    peek < end && line[peek] == '(' -> emitter.emit(s, i, EditorColorScheme.FUNCTION_NAME)
                }
                continue
            }
            i++
        }
        return inBlockComment
    }

    private fun findPhpOpen(line: String, from: Int): Int {
        var searchFrom = from
        while (searchFrom < line.length) {
            val idx = line.indexOf("<?", searchFrom)
            if (idx < 0) return -1
            if (line.startsWith("<?xml", idx, ignoreCase = true)) {
                searchFrom = idx + 5
                continue
            }
            return idx
        }
        return -1
    }

}
