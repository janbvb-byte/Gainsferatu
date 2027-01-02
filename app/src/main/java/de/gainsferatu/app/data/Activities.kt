package de.gainsferatu.app.data

import kotlinx.serialization.Serializable

/** Was eine Trainingsart erfasst. Jede nutzt genau eine Vorlage. */
enum class Template { KRAFT, INTERVALLE, STRECKE, KLETTERN, BAHNEN, ZEIT }

enum class ActivityGroup(val label: String) {
    DRAUSSEN("Draußen"),
    FITNESS("Fitness"),
    BALL("Ball"),
    WASSER("Wasser"),
    WINTER("Winter"),
    KAMPF("Kampf"),
    EIGENE("Eigene"),
}

enum class Intensity(val label: String) { LOCKER("Locker"), MITTEL("Mittel"), HART("Hart") }

/** Selbst angelegte Trainingsart. */
@Serializable
data class CustomActivity(val id: String = "eigene-${newId()}", val name: String, val intensity: Intensity = Intensity.MITTEL)

/**
 * Eine Trainingsart. [met] ist der Energieverbrauch für locker, mittel und hart aus dem Compendium of Physical
 * Activities 2024 (pacompendium.com).
 */
data class Activity(
    val id: String,
    val name: String,
    val group: ActivityGroup,
    val template: Template,
    val met: List<Double>,
    /** Zusatz zu den drei Intensitäten, zum Beispiel Yogastile. */
    val levels: List<String> = emptyList(),
    /** Weitere Namen, unter denen alte Einheiten und die Uhr diese Art führen. */
    val aliases: Set<String> = emptySet(),
    /** Beim Nachtragen lässt sich eine Strecke angeben. */
    val far: Boolean = template == Template.STRECKE || template == Template.BAHNEN,
    /** Zu Fuß ohne Laufen: Tempo und Anstieg bestimmen die Kalorien. */
    val onFoot: Boolean = false,
    /** Tempo als Minuten je Kilometer statt km/h. */
    val pace: Boolean = false,
) {
    fun met(intensity: Intensity): Double = met[intensity.ordinal]

    /** Weg und Höhe zeichnet das Handy auf. */
    val gps: Boolean get() = template == Template.STRECKE
}

/** Ein Boulder oder eine Route. */
@Serializable
data class Climb(val grade: String, val tries: Int = 1, val done: Boolean = true)

object Activities {
    const val STRENGTH = "kraft"
    const val HIIT = "hiit"
    const val RUN = "laufen"
    const val BOULDER = "bouldern"
    const val FERRATA = "klettersteig"
    val DOWNHILL = setOf("ski", "snowboard")

    private fun a(
        id: String, name: String, group: ActivityGroup, template: Template, low: Double, mid: Double, high: Double,
        levels: List<String> = emptyList(), aliases: Set<String> = emptySet(),
        far: Boolean = template == Template.STRECKE || template == Template.BAHNEN, onFoot: Boolean = false, pace: Boolean = false,
    ) = Activity(id, name, group, template, listOf(low, mid, high), levels, aliases, far, onFoot, pace)

    val all: List<Activity> = listOf(
        a(STRENGTH, "Kraft", ActivityGroup.FITNESS, Template.KRAFT, 3.5, 5.0, 6.0, aliases = setOf("Krafttraining", "Eigengewichtstraining")),
        a(HIIT, "HIIT", ActivityGroup.FITNESS, Template.INTERVALLE, 7.0, 7.0, 11.0),
        a("zirkel", "Zirkeltraining", ActivityGroup.FITNESS, Template.INTERVALLE, 3.5, 5.0, 7.5),
        a("crosstrainer", "Crosstrainer", ActivityGroup.FITNESS, Template.ZEIT, 5.0, 5.0, 9.0, far = true),
        a("heimtrainer", "Heimtrainer", ActivityGroup.FITNESS, Template.ZEIT, 4.0, 6.0, 8.0, far = true),
        a("rudergeraet", "Rudergerät", ActivityGroup.FITNESS, Template.ZEIT, 5.0, 7.3, 11.0, far = true),
        a("stepper", "Stepper", ActivityGroup.FITNESS, Template.ZEIT, 4.5, 6.8, 9.3, aliases = setOf("Treppensteigen")),
        a("seilspringen", "Seilspringen", ActivityGroup.FITNESS, Template.ZEIT, 8.3, 11.8, 12.3),
        a("aerobic", "Aerobic und Kurse", ActivityGroup.FITNESS, Template.ZEIT, 5.5, 7.3, 9.0, aliases = setOf("Kurs", "Aerobic")),
        a("tanzen", "Tanzen", ActivityGroup.FITNESS, Template.ZEIT, 3.0, 5.0, 9.8),
        a("yoga", "Yoga", ActivityGroup.FITNESS, Template.ZEIT, 2.3, 2.7, 4.0, listOf("Hatha, Yin", "Vinyasa", "Power Yoga")),
        a("pilates", "Pilates", ActivityGroup.FITNESS, Template.ZEIT, 1.8, 2.8, 2.8),
        a("dehnen", "Dehnen", ActivityGroup.FITNESS, Template.ZEIT, 2.3, 2.3, 2.3, aliases = setOf("Mobility")),
        a("turnen", "Turnen", ActivityGroup.FITNESS, Template.ZEIT, 3.8, 3.8, 3.8),
        a("trampolin", "Trampolin", ActivityGroup.FITNESS, Template.ZEIT, 6.3, 6.3, 10.3),

        a("wandern", "Wandern", ActivityGroup.DRAUSSEN, Template.STRECKE, 3.8, 5.3, 7.8, onFoot = true),
        a("spazieren", "Spazieren", ActivityGroup.DRAUSSEN, Template.STRECKE, 2.8, 3.8, 4.8, aliases = setOf("Gehen"), onFoot = true),
        a(RUN, "Laufen", ActivityGroup.DRAUSSEN, Template.STRECKE, 7.8, 9.3, 11.0, aliases = setOf("Lauf"), pace = true),
        a("trailrunning", "Trailrunning", ActivityGroup.DRAUSSEN, Template.STRECKE, 7.8, 9.3, 11.0, pace = true),
        a("nordic", "Nordic Walking", ActivityGroup.DRAUSSEN, Template.STRECKE, 4.3, 5.3, 8.5, pace = true),
        a("rad", "Radfahren", ActivityGroup.DRAUSSEN, Template.STRECKE, 5.8, 8.0, 10.0),
        a("mtb", "Mountainbike", ActivityGroup.DRAUSSEN, Template.STRECKE, 5.8, 8.5, 14.0),
        a(BOULDER, "Bouldern", ActivityGroup.DRAUSSEN, Template.KLETTERN, 5.8, 5.8, 7.3),
        a("klettern", "Klettern", ActivityGroup.DRAUSSEN, Template.KLETTERN, 5.8, 5.8, 7.3),
        a(FERRATA, "Klettersteig", ActivityGroup.DRAUSSEN, Template.KLETTERN, 5.8, 5.8, 8.0),
        a("inlineskaten", "Inlineskaten", ActivityGroup.DRAUSSEN, Template.STRECKE, 7.0, 7.5, 9.8, aliases = setOf("Skaten")),
        a("skateboard", "Skateboard", ActivityGroup.DRAUSSEN, Template.ZEIT, 5.0, 5.0, 6.0),
        a("reiten", "Reiten", ActivityGroup.DRAUSSEN, Template.STRECKE, 5.5, 5.5, 5.5),
        a("golf", "Golf", ActivityGroup.DRAUSSEN, Template.ZEIT, 3.5, 4.3, 4.5),

        a("fussball", "Fußball", ActivityGroup.BALL, Template.ZEIT, 7.0, 7.0, 9.5),
        a("basketball", "Basketball", ActivityGroup.BALL, Template.ZEIT, 7.5, 7.5, 8.0),
        a("volleyball", "Volleyball", ActivityGroup.BALL, Template.ZEIT, 3.0, 4.0, 6.0),
        a("beachvolleyball", "Beachvolleyball", ActivityGroup.BALL, Template.ZEIT, 8.0, 8.0, 8.0),
        a("handball", "Handball", ActivityGroup.BALL, Template.ZEIT, 8.0, 8.0, 12.0),
        a("hockey", "Hockey", ActivityGroup.BALL, Template.ZEIT, 7.8, 7.8, 7.8),
        a("tennis", "Tennis", ActivityGroup.BALL, Template.ZEIT, 4.5, 6.8, 8.0),
        // Steht nicht im Compendium, gerechnet wie Tennis.
        a("padel", "Padel", ActivityGroup.BALL, Template.ZEIT, 4.5, 6.8, 8.0),
        a("tischtennis", "Tischtennis", ActivityGroup.BALL, Template.ZEIT, 4.0, 4.0, 4.0),
        a("badminton", "Badminton", ActivityGroup.BALL, Template.ZEIT, 5.5, 7.0, 9.0),
        a("squash", "Squash", ActivityGroup.BALL, Template.ZEIT, 7.3, 7.3, 12.0),
        a("frisbee", "Frisbee", ActivityGroup.BALL, Template.ZEIT, 3.0, 3.0, 8.0),

        a("schwimmen", "Schwimmen", ActivityGroup.WASSER, Template.BAHNEN, 5.3, 5.8, 9.8),
        a("freiwasser", "Freiwasserschwimmen", ActivityGroup.WASSER, Template.ZEIT, 6.0, 6.0, 10.5, far = true),
        a("aquafitness", "Aquafitness", ActivityGroup.WASSER, Template.ZEIT, 3.8, 5.5, 7.5),
        a("rudern", "Rudern", ActivityGroup.WASSER, Template.STRECKE, 3.5, 5.8, 12.5),
        a("kajak", "Kajak", ActivityGroup.WASSER, Template.STRECKE, 5.0, 5.0, 9.0),
        a("sup", "Stand-up-Paddling", ActivityGroup.WASSER, Template.STRECKE, 2.8, 5.0, 9.8, aliases = setOf("SUP")),
        a("surfen", "Surfen", ActivityGroup.WASSER, Template.ZEIT, 3.0, 3.0, 5.0),
        a("windsurfen", "Windsurfen", ActivityGroup.WASSER, Template.ZEIT, 3.0, 5.0, 11.0),
        a("segeln", "Segeln", ActivityGroup.WASSER, Template.ZEIT, 2.0, 3.0, 4.5),
        a("tauchen", "Tauchen", ActivityGroup.WASSER, Template.ZEIT, 5.3, 5.8, 7.0),
        a("wasserball", "Wasserball", ActivityGroup.WASSER, Template.ZEIT, 10.0, 10.0, 10.0),

        a("ski", "Ski", ActivityGroup.WINTER, Template.STRECKE, 4.3, 6.3, 8.0),
        a("snowboard", "Snowboard", ActivityGroup.WINTER, Template.STRECKE, 4.3, 6.3, 8.0),
        a("langlauf", "Langlauf", ActivityGroup.WINTER, Template.STRECKE, 7.0, 8.5, 11.3),
        // Steht nicht einzeln im Compendium, gerechnet wie Langlauf.
        a("skitour", "Skitour", ActivityGroup.WINTER, Template.STRECKE, 7.0, 8.5, 11.3),
        a("schneeschuh", "Schneeschuhwandern", ActivityGroup.WINTER, Template.STRECKE, 5.3, 5.3, 10.0),
        a("eislaufen", "Eislaufen", ActivityGroup.WINTER, Template.ZEIT, 5.5, 7.0, 9.0),
        a("eishockey", "Eishockey", ActivityGroup.WINTER, Template.ZEIT, 8.0, 8.0, 10.0),
        a("rodeln", "Rodeln", ActivityGroup.WINTER, Template.ZEIT, 7.0, 7.0, 7.0),

        a("boxen", "Boxen", ActivityGroup.KAMPF, Template.ZEIT, 7.8, 9.3, 12.3, listOf("Sparring", "Boxrunden", "Im Ring")),
        a("kampfsport", "Kampfsport", ActivityGroup.KAMPF, Template.ZEIT, 5.3, 10.3, 10.3),
    )

    val byId: Map<String, Activity> = all.associateBy { it.id }
    private val byTitle: Map<String, Activity> = all.flatMap { a -> (a.aliases + a.name).map { it.lowercase() to a } }.toMap()

    /** Im Compendium entsprechen 3, 5 und 8 leichter, mäßiger und anstrengender Bewegung. */
    private val anyMet = listOf(3.0, 5.0, 8.0)

    private fun other(id: String, name: String, met: List<Double> = anyMet, template: Template = Template.ZEIT) =
        Activity(id, name, ActivityGroup.EIGENE, template, met, far = true)

    fun of(custom: CustomActivity): Activity = other(custom.id, custom.name)

    fun titled(title: String): Activity = byTitle[title.trim().lowercase()]
        ?: if (title.contains("HIIT", ignoreCase = true)) other("titel:$title", title, byId.getValue(HIIT).met, Template.INTERVALLE) else other("titel:$title", title)

    /** Trainingsart einer Einheit, auch für alte Einheiten und solche von der Uhr. */
    fun of(s: Session): Activity = when {
        s.activity != null -> byId[s.activity] ?: other(s.activity, s.title)
        s.kind == SessionKind.KRAFT -> byId.getValue(STRENGTH)
        s.kind == SessionKind.LAUF -> byId.getValue(RUN)
        else -> titled(s.title)
    }

    // ---- Schwierigkeit beim Klettern ----

    private val fb = listOf("3", "4", "4+", "5", "5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+", "7B", "7B+", "7C", "7C+", "8A", "8A+", "8B", "8B+", "8C", "8C+", "9A")
    private val uiaa = listOf("3", "4-", "4", "4+", "5-", "5", "5+", "6-", "6", "6+", "7-", "7", "7+", "8-", "8", "8+", "9-", "9", "9+", "10-", "10", "10+", "11-", "11", "11+")
    private val french = listOf("3", "4a", "4b", "4c", "5a", "5b", "5c", "6a", "6a+", "6b", "6b+", "6c", "6c+", "7a", "7a+", "7b", "7b+", "7c", "7c+", "8a", "8a+", "8b", "8b+", "8c", "8c+", "9a", "9a+")
    private val ferrata = listOf("A", "A/B", "B", "B/C", "C", "C/D", "D", "D/E", "E", "E/F", "F")

    fun grades(activity: String, frenchScale: Boolean): List<String> = when (activity) {
        BOULDER -> fb
        FERRATA -> ferrata
        else -> if (frenchScale) french else uiaa
    }

    fun scaleName(activity: String, frenchScale: Boolean): String = when (activity) {
        BOULDER -> "Fb-Skala"
        FERRATA -> "Klettersteig-Skala"
        else -> if (frenchScale) "Französisch" else "UIAA"
    }

    /** Der schwerste geschaffte Grad. Verschiedene Skalen lassen sich nicht vergleichen, es gilt die häufigere. */
    fun hardest(activity: String, climbs: List<Climb>): String? {
        val done = climbs.filter { it.done }.map { it.grade }
        if (done.isEmpty()) return null
        val scale = listOf(grades(activity, false), grades(activity, true)).maxBy { s -> done.count { it in s } }
        return done.filter { it in scale }.maxByOrNull(scale::indexOf)
    }
}

/** Trainingsart, die gerade läuft. Der Weg liegt nicht hier, sondern in einer eigenen Datei. */
@Serializable
data class LiveActivity(
    val id: String = newId(),
    val activity: String,
    val startedAt: Long,
    val pausedAt: Long? = null,
    val pausedTotal: Long = 0,
    val intensity: Intensity = Intensity.MITTEL,
    val packKg: Double = 0.0,
    val goalKm: Double? = null,
    val goalMin: Int? = null,
    val laneM: Int = 25,
    val laps: Int = 0,
    val climbs: List<Climb> = emptyList(),
) {
    fun elapsedMs(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotal).coerceAtLeast(0)
}
