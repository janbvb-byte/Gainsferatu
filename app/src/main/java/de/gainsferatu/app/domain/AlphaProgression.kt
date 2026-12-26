package de.gainsferatu.app.domain

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Lädt einen Plan, den jemand in Alpha Progression über "Teilen" freigegeben hat. */
object AlphaProgression {
    private val link = Regex("""(?:alphaprogression\.com/(?:[a-z]{2}/)?|alphaprogression://)([A-Za-z0-9]{4,16})(?![A-Za-z0-9/-])""")

    /** Kennung des Plans aus einem Link oder einem ganzen Teilen-Text. */
    fun code(text: String): String? = link.find(text)?.groupValues?.get(1)

    fun url(code: String) = "https://alphaprogression.com/de/$code"

    private val card = Regex("""<h3[^>]*>(.*?)</h3>(.*?)(?=<h3|</main>|$)""", RegexOption.DOT_MATCHES_ALL)
    private val entry = Regex(
        """<li([^>]*)>.*?class="title"[^>]*>(.*?)</div>.*?class="subtitle"[^>]*>(.*?)</div>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val title = Regex("""<h1[^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL)
    private val number = Regex("""\d+""")

    /** Liest die Planseite: je Tag eine Karte, je Übung "Name · Gerät" und "4 Sätze · 8-12 Wdh". */
    fun parse(html: String): RawPlan {
        val content = html.substringAfter("shared-content", "")
        val notes = mutableListOf<String>()
        val days = card.findAll(content).map { c ->
            val items = entry.findAll(c.groupValues[2]).mapNotNull { e ->
                val (attributes, rawName, rawSets) = e.destructured
                val parts = text(rawName).split('·').map { it.trim() }
                val gear = parts.drop(1).lastOrNull()?.let(ExerciseMatcher::equipment)
                val name = if (gear != null) parts.dropLast(1).joinToString(" · ") else parts.joinToString(" · ")
                val facts = text(rawSets).split('·')
                val sets = number.find(facts.first())?.value?.toInt()
                val reps = facts.getOrNull(1)?.let { f -> number.findAll(f).map { it.value.toInt() }.toList() }.orEmpty()
                if (sets == null || reps.isEmpty()) {
                    notes += "$name hat keine Angabe zu Sätzen oder Wiederholungen und fehlt deshalb."
                    return@mapNotNull null
                }
                PlanImport.item(name, gear, sets, reps.min(), reps.max(), null)
                    .copy(superset = "supersets" in attributes && "last" !in attributes)
            }.toList()
            RawDay(text(c.groupValues[1]), items)
        }.filter { it.items.isNotEmpty() }.toList()
        if (days.isEmpty()) {
            throw PlanImportException("Unter diesem Link finde ich keinen Plan. Füg ihn stattdessen als Text ein und schick mir den Link per E-Mail-Knopf.")
        }
        return RawPlan(title.find(content)?.let { text(it.groupValues[1]) }, days, notes)
    }

    /** Text ohne Tags, Sonderzeichen und unsichtbare Trennstriche. */
    private fun text(html: String): String = html
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&shy;", "").replace("&amp;", "&")
        .replace("\u00AD", "").replace(Regex("[\\s\u00A0]+"), " ").trim()

    /** Blockiert und gehört deshalb in einen Hintergrund-Thread. */
    fun download(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept-Language", "de")
            if (connection.responseCode == 404) throw PlanImportException("Diesen Plan gibt es bei Alpha Progression nicht mehr.")
            if (connection.responseCode != 200) throw IOException("Antwort ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            connection.disconnect()
        }
    }
}
