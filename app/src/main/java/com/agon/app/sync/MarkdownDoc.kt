package com.agon.app.sync

/** Thrown when a file cannot be understood safely; callers keep the file and report it. */
class MalformedMarkdown(message: String) : Exception(message)

/**
 * A Markdown file as key/value pairs. Front-matter keys are used as-is; body sections use the
 * reserved keys [DESCRIPTION], [NOTES] and [EXTRA] so a file can be merged field by field.
 */
data class MarkdownDoc(
    val fields: Map<String, String>,
    val h1: String? = null,
    val checked: Boolean? = null,
    val generated: List<String> = emptyList(),
) {
    operator fun get(key: String): String = fields[key].orEmpty()
    fun with(vararg pairs: Pair<String, String>) = copy(fields = fields + pairs)

    /** The title and completion state appear twice in a file. Whichever copy was edited wins. */
    fun resolveDuplicates(base: MarkdownDoc?): MarkdownDoc {
        var f = fields
        if (!h1.isNullOrBlank() && this["type"] in TITLED) {
            val title = f["title"]
            if (title.isNullOrBlank() || (base != null && title == base["title"] && h1 != title.trim())) f = f + ("title" to h1)
        }
        if (checked != null && f["type"] == "task") {
            val done = f["done"]
            if (done == null || (base != null && done == base["done"] && checked.toString() != done)) f = f + ("done" to checked.toString())
        }
        return copy(fields = f)
    }

    companion object {
        const val DESCRIPTION = "@description"
        const val NOTES = "@notes"
        const val EXTRA = "@extra"
        private val TITLED = setOf("", "workspace", "goal", "project", "milestone", "task")

        private val QUOTED = setOf("title", "category", "color", "time")
        val KNOWN = setOf(
            "planner", "type", "id", "workspace", "title", "year", "month", "category", "goal", "milestone", "start", "end",
            "date", "time", "deadline", "priority", "color", "status", "done", "progress", "completed", "archived", "created",
            "updated", "period", "closed", "closed_tasks", "closed_tasks_done", "closed_milestones", "closed_milestones_done", "closed_percent",
        )
        private val KEY = Regex("^([A-Za-z_][\\w .-]*?):(?:\\s(.*)|)$")
        private val OPEN = Regex("^\\s*<!-- planner:(description|notes|generated) -->\\s*$")
        private val CLOSE = Regex("^\\s*<!-- /planner:(description|notes|generated) -->\\s*$")
        private val DONE_LINE = Regex("^\\s*[-*] \\[([ xX])] Done\\s*$")

        // ---------- writing ----------

        fun render(doc: MarkdownDoc, heading: String, generated: String, descriptionHeading: String = "Description"): String = buildString {
            append("---\n")
            doc.fields.forEach { (k, v) -> if (!k.startsWith("@")) append("$k: ${scalar(k, v)}".trimEnd(' ')).append("\n") }
            if (doc[EXTRA].isNotBlank()) append(doc[EXTRA].trimEnd('\n')).append("\n")
            append("---\n\n# ").append(heading).append("\n\n## ").append(descriptionHeading).append("\n\n")
            block("description", escape(doc[DESCRIPTION]))
            append("\n")
            if (generated.isNotBlank()) {
                block("generated", "\n" + generated.trim('\n') + "\n")
                append("\n")
            }
            append("## Notes\n\n")
            block("notes", escape(doc[NOTES]))
        }

        private fun StringBuilder.block(name: String, text: String) {
            append("<!-- planner:").append(name).append(" -->\n")
            if (text.isNotEmpty()) append(text).append("\n")
            append("<!-- /planner:").append(name).append(" -->\n")
        }

        private fun scalar(key: String, v: String): String =
            if (key !in QUOTED) v else "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t") + "\""

        private val TO_ESCAPE = Regex("<!-- (\\\\*/?planner:)")
        private val TO_UNESCAPE = Regex("<!-- \\\\(\\\\*/?planner:)")
        private fun escape(s: String) = clean(s).replace(TO_ESCAPE) { "<!-- \\" + it.groupValues[1] }
        private fun unescape(s: String) = s.replace(TO_UNESCAPE) { "<!-- " + it.groupValues[1] }
        fun clean(s: String) = s.replace("\r\n", "\n").replace('\r', '\n')

        // ---------- reading ----------

        fun parse(raw: String): MarkdownDoc {
            val lines = clean(raw.removePrefix("\uFEFF")).split("\n")
            val fields = LinkedHashMap<String, String>()
            var bodyStart = 0
            if (lines.first().trimEnd() == "---") {
                val end = (1 until lines.size).firstOrNull { lines[it].trimEnd() == "---" }
                    ?: throw MalformedMarkdown("The properties block at the top is not closed with ---")
                parseFrontMatter(lines.subList(1, end), fields)
                bodyStart = end + 1
            }
            return parseBody(lines.subList(bodyStart, lines.size), fields)
        }

        private fun parseFrontMatter(lines: List<String>, out: MutableMap<String, String>) {
            val extra = StringBuilder()
            var i = 0
            while (i < lines.size) {
                val m = KEY.find(lines[i])
                var j = i + 1
                while (j < lines.size && m != null && (lines[j].startsWith(" ") || lines[j].startsWith("\t") || lines[j].startsWith("- "))) j++
                val key = m?.groupValues?.get(1)
                if (key != null && key in KNOWN) {
                    val head = m.groupValues[2].trim()
                    val more = lines.subList(i + 1, j).joinToString(" ") { it.trim() }
                    out[key] = unquote(if (head in setOf(">", ">-", "|", "|-")) more else "$head $more".trim())
                } else if (lines[i].isNotBlank()) {
                    lines.subList(i, j).forEach { extra.append(it).append("\n") }
                }
                i = j
            }
            out[EXTRA] = extra.toString().trimEnd('\n')
        }

        private fun unquote(v: String): String = when {
            v.length >= 2 && v.startsWith("\"") && v.endsWith("\"") -> buildString {
                var i = 1
                while (i < v.length - 1) {
                    if (v[i] == '\\' && i + 1 < v.length - 1) {
                        i++
                        append(when (v[i]) { 'n' -> '\n'; 't' -> '\t'; else -> v[i] })
                    } else append(v[i])
                    i++
                }
            }
            v.length >= 2 && v.startsWith("'") && v.endsWith("'") -> v.substring(1, v.length - 1).replace("''", "'")
            v == "null" || v == "~" -> ""
            else -> v.substringBefore(" #").trim()
        }

        private fun parseBody(lines: List<String>, fields: MutableMap<String, String>): MarkdownDoc {
            val marked = HashMap<String, MutableList<String>>()
            val loose = LinkedHashMap<String, MutableList<String>>()
            var h1: String? = null
            var inside: String? = null
            var section = "loose"
            for (line in lines) {
                val open = OPEN.find(line)?.groupValues?.get(1)
                val close = CLOSE.find(line)?.groupValues?.get(1)
                when {
                    open != null -> { inside = open; marked.getOrPut(open) { mutableListOf() } }
                    close != null -> { inside = null; section = if (close == "generated") "loose" else close }
                    inside != null -> marked.getValue(inside).add(line)
                    h1 == null && line.startsWith("# ") -> h1 = line.drop(2).trim()
                    line.trim() == "## Description" || line.trim() == "## Focus" -> section = "description"
                    line.trim() == "## Notes" -> section = "notes"
                    else -> {
                        // Text typed outside our markers is kept: below its heading, or in the notes.
                        if (Regex("^#{1,6} .*").matches(line)) section = "loose"
                        loose.getOrPut(section) { mutableListOf() }.add(line)
                    }
                }
            }
            fun join(name: String, vararg more: String): String? {
                val own = marked[name]?.joinToString("\n")?.let(::unescape)
                val outside = (listOf(name) + more).mapNotNull { loose[it]?.joinToString("\n")?.trim('\n', ' ')?.ifBlank { null } }
                if (own == null && outside.isEmpty()) return null
                return (listOfNotNull(own?.ifEmpty { null }) + outside).joinToString("\n\n")
            }
            join("description")?.let { fields[DESCRIPTION] = it }
            join("notes", "loose")?.let { fields[NOTES] = it }
            val gen = marked["generated"].orEmpty()
            return MarkdownDoc(fields, h1, gen.firstNotNullOfOrNull { l -> DONE_LINE.find(l)?.let { it.groupValues[1] != " " } }, gen)
        }
    }
}

/** Result of a field-by-field three-way merge. */
data class Merge(val doc: MarkdownDoc, val conflict: Boolean, val keptOurs: Boolean = true)

object Merger {
    private val VOLATILE = setOf("updated", "progress", "planner", "type", "id", "workspace")

    /**
     * Fields changed on only one side are combined. If both sides changed the same field the app's
     * value stays and [Merge.conflict] tells the caller to keep a copy of the other file.
     * Without a common base, the most recently updated side wins.
     */
    fun merge(base: MarkdownDoc?, ours: MarkdownDoc, theirs: MarkdownDoc): Merge {
        val differing = theirs.fields.keys.filter { it !in VOLATILE && theirs[it] != ours[it] }
        if (differing.isEmpty()) return Merge(ours, false)
        if (base == null) {
            val theirsNewer = theirs["updated"] > ours["updated"]
            return if (theirsNewer) Merge(ours.copy(fields = ours.fields + differing.associateWith { theirs[it] }), true, keptOurs = false)
            else Merge(ours, true)
        }
        val out = LinkedHashMap(ours.fields)
        var conflict = false
        for (k in differing) {
            if (theirs[k] == base[k]) continue
            if (ours[k] == base[k]) out[k] = theirs[k] else if (k != "completed") conflict = true
        }
        return Merge(ours.copy(fields = out), conflict)
    }
}
