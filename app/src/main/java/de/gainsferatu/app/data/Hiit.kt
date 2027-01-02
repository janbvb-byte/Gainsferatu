package de.gainsferatu.app.data

import kotlinx.serialization.Serializable

/** Körperbereich, damit sich beim Mischen nicht dieselben Muskeln sofort wiederholen. */
enum class HiitZone { BEINE, OBEN, BAUCH, AUSDAUER }

/** Was eine Übung fürs HIIT ausmacht. */
data class HiitMove(
    val id: String,
    val zone: HiitZone,
    /** 1 leicht, 2 mittel, 3 schwer. Selbst eingeschätzt. */
    val level: Int,
    /** Hinweis während der Übung, bewusst kurz. */
    val cue: String,
    /** Leise Übung, die den Sprung ersetzt. Null, wenn die Übung selbst leise ist. */
    val quiet: String? = null,
    /** Braucht etwas aus der Umgebung und kommt deshalb nicht in die zufällige Mischung. */
    val needsWall: Boolean = false,
) {
    val jump: Boolean get() = quiet != null
    val levelName: String get() = listOf("leicht", "mittel", "schwer")[level - 1]
}

object HiitMoves {
    private fun h(id: String, zone: HiitZone, level: Int, cue: String, quiet: String? = null, wall: Boolean = false) = HiitMove(id, zone, level, cue, quiet, wall)

    val all: List<HiitMove> = listOf(
        // Beine
        h("kniebeuge_kg", HiitZone.BEINE, 1, "Gewicht auf die Fersen, Brust raus"),
        h("ausfallschritt_kg", HiitZone.BEINE, 1, "Oberkörper aufrecht, Seiten wechseln"),
        h("ausfallschritt_rueck", HiitZone.BEINE, 1, "Weit nach hinten, Seiten wechseln"),
        h("sumo_kg", HiitZone.BEINE, 1, "Breit stehen, Knie nach außen"),
        h("kniebeuge_seitschritt", HiitZone.BEINE, 1, "Tief bleiben beim Schritt"),
        h("kniebeuge_knieheben", HiitZone.BEINE, 1, "Oben ein Knie zur Brust"),
        h("glute_bridge", HiitZone.BEINE, 1, "Oben das Gesäß fest anspannen"),
        h("ausfallschritt_seite", HiitZone.BEINE, 2, "Ferse am Boden, Gesäß nach hinten"),
        h("ausfallschritt_boxen", HiitZone.BEINE, 2, "Schlag mit der Gegenhand"),
        h("boxhocke", HiitZone.BEINE, 2, "Unten bleiben, gerade schlagen"),
        h("wandsitz", HiitZone.BEINE, 2, "Knie im rechten Winkel, atmen", wall = true),
        h("skater", HiitZone.BEINE, 2, "Seitlich springen, kurz abfangen", "ausfallschritt_seite"),
        h("squat_jacks", HiitZone.BEINE, 2, "In die Hocke springen, Rücken gerade", "kniebeuge_seitschritt"),
        h("kniebeugensprung", HiitZone.BEINE, 2, "Weich landen, gleich wieder tief", "kniebeuge_kg"),
        h("froschsprung", HiitZone.BEINE, 3, "Tief in die Hocke, weich landen", "sumo_kg"),
        h("ausfallsprung", HiitZone.BEINE, 3, "Beine in der Luft wechseln", "ausfallschritt_rueck"),
        h("hocksprung", HiitZone.BEINE, 3, "Knie zur Brust, weich landen", "kniebeuge_knieheben"),
        // Arme, Brust, Rücken
        h("liegestuetz_knie", HiitZone.OBEN, 1, "Hüfte gestreckt lassen"),
        h("bird_dog", HiitZone.OBEN, 1, "Arm und Gegenbein lang strecken"),
        h("superman", HiitZone.OBEN, 1, "Arme und Beine nur leicht anheben"),
        h("liegestuetz", HiitZone.OBEN, 2, "Körper gerade, Ellenbogen nah"),
        h("walkouts", HiitZone.OBEN, 2, "Mit den Händen bis in den Stütz"),
        h("schultertippen", HiitZone.OBEN, 2, "Hüfte ruhig halten"),
        h("baerengang", HiitZone.OBEN, 2, "Knie knapp über dem Boden"),
        h("liegestuetz_eng", HiitZone.OBEN, 3, "Hände eng, Ellenbogen am Körper"),
        h("pike_liegestuetz", HiitZone.OBEN, 3, "Hüfte hoch, Kopf zwischen die Hände"),
        h("liegestuetz_explosiv", HiitZone.OBEN, 3, "Kräftig abdrücken, weich landen", "liegestuetz"),
        h("donkey_kicks", HiitZone.OBEN, 3, "Gewicht auf die Hände, kontrolliert", "baerengang"),
        // Bauch
        h("plank", HiitZone.BAUCH, 1, "Bauch fest, Hüfte auf einer Linie"),
        h("crunch", HiitZone.BAUCH, 1, "Nur die Schultern heben"),
        h("dead_bug", HiitZone.BAUCH, 1, "Unteren Rücken am Boden lassen"),
        h("knie_ellenbogen", HiitZone.BAUCH, 1, "Aus dem Rumpf drehen"),
        h("bergsteiger", HiitZone.BAUCH, 2, "Hüfte tief, Knie schnell zur Brust"),
        h("bergsteiger_diagonal", HiitZone.BAUCH, 2, "Knie zum anderen Ellenbogen"),
        h("bergsteiger_breit", HiitZone.BAUCH, 2, "Fuß außen neben die Hand"),
        h("fahrrad_crunch", HiitZone.BAUCH, 2, "Ellenbogen zum anderen Knie"),
        h("flutter_kicks", HiitZone.BAUCH, 2, "Beine lang, kleine Bewegungen"),
        h("sprinter_situp", HiitZone.BAUCH, 2, "Knie zum Gegenarm, langsam abrollen"),
        h("russian_twist", HiitZone.BAUCH, 2, "Schultern mitdrehen"),
        h("sit_up", HiitZone.BAUCH, 2, "Langsam zurückrollen"),
        h("reverse_crunch", HiitZone.BAUCH, 2, "Becken einrollen, ohne Schwung"),
        h("beinheben_liegend", HiitZone.BAUCH, 2, "Unteren Rücken am Boden lassen"),
        h("plank_jacks", HiitZone.BAUCH, 2, "Füße auf und zu, Hüfte ruhig", "schultertippen"),
        h("klappmesser", HiitZone.BAUCH, 3, "Hände zu den Füßen, langsam ab"),
        // Ausdauer
        h("marschieren", HiitZone.AUSDAUER, 1, "Knie hoch, Arme mitnehmen"),
        h("seil_klettern", HiitZone.AUSDAUER, 1, "Weit nach oben greifen"),
        h("laufen_stelle", HiitZone.AUSDAUER, 1, "Locker auf den Fußballen", "marschieren"),
        h("laufen_boxen", HiitZone.AUSDAUER, 1, "Gerade schlagen, Füße laufen weiter", "seil_klettern"),
        h("mumienkicks", HiitZone.AUSDAUER, 1, "Beine lang, Arme kreuzen", "knie_ellenbogen"),
        h("hasenhuepfer", HiitZone.AUSDAUER, 1, "Klein und schnell hüpfen", "marschieren"),
        h("anfersen", HiitZone.AUSDAUER, 1, "Fersen zum Gesäß", "marschieren"),
        h("seilspringen_ohne", HiitZone.AUSDAUER, 1, "Flach springen, Handgelenke drehen", "seil_klettern"),
        h("hampelmann", HiitZone.AUSDAUER, 1, "Weich auf den Fußballen landen", "seil_klettern"),
        h("high_knees", HiitZone.AUSDAUER, 2, "Knie bis auf Hüfthöhe", "marschieren"),
        h("sprint_shuffle", HiitZone.AUSDAUER, 2, "Tief bleiben, schnelle Füße", "boxhocke"),
        h("hampelmann_sprint", HiitZone.AUSDAUER, 2, "Vier Hampelmänner, dann Sprint", "seil_klettern"),
        h("seitspruenge", HiitZone.AUSDAUER, 2, "Über eine gedachte Linie", "kniebeuge_seitschritt"),
        h("burpee_ruhig", HiitZone.AUSDAUER, 2, "Füße setzen statt springen"),
        h("burpees", HiitZone.AUSDAUER, 3, "Hüfte im Stütz fest, hoch springen", "burpee_ruhig"),
        h("air_jacks", HiitZone.AUSDAUER, 3, "In der Luft spreizen, weich landen", "seil_klettern"),
    )

    val byId: Map<String, HiitMove> = all.associateBy { it.id }

    /** Nur fürs HIIT gedacht. Der Coach schlägt sie nicht als Ersatz im Krafttraining vor. */
    val hiitOnly: Set<String> = (
        "marschieren ausfallschritt_rueck ausfallschritt_seite sumo_kg kniebeuge_seitschritt kniebeuge_knieheben boxhocke " +
            "ausfallschritt_boxen knie_ellenbogen seil_klettern walkouts schultertippen liegestuetz_knie baerengang burpee_ruhig " +
            "fahrrad_crunch bird_dog dead_bug flutter_kicks sprinter_situp laufen_stelle laufen_boxen sprint_shuffle mumienkicks " +
            "hampelmann_sprint hasenhuepfer froschsprung ausfallsprung air_jacks skater squat_jacks anfersen seilspringen_ohne " +
            "seitspruenge plank_jacks bergsteiger_diagonal bergsteiger_breit hocksprung donkey_kicks liegestuetz_explosiv"
        ).split(' ').toSet()
}

/** Ein HIIT-Workout, mitgeliefert, zufällig gemischt oder selbst zusammengestellt. */
@Serializable
data class HiitWorkout(
    val id: String = newId(),
    val name: String,
    val exercises: List<String>,
    val workSec: Int = 40,
    val restSec: Int = 20,
    val rounds: Int = 1,
    /** Bestimmt die Kalorien. */
    val level: Intensity = Intensity.MITTEL,
    /** Springende Übungen gegen leise tauschen. */
    val quiet: Boolean = false,
    /** Zufällig gemischt, lässt sich neu mischen. */
    val random: Boolean = false,
) {
    /** Was wirklich gemacht wird. */
    val moves: List<String> get() = if (quiet) withoutJumps(exercises) else exercises
    val intervals: Int get() = exercises.size * rounds
    val seconds: Long get() = if (intervals == 0) 0 else (intervals * workSec + (intervals - 1) * restSec).toLong()
    val jumps: Int get() = exercises.count { HiitMoves.byId[it]?.jump == true }

    companion object {
        /** Jeder Sprung bekommt seine leise Variante. Kommt die schon vor, tut es eine andere aus demselben Bereich. */
        fun withoutJumps(list: List<String>): List<String> {
            val used = list.filterTo(mutableSetOf()) { HiitMoves.byId[it]?.jump != true }
            val swaps = mutableMapOf<String, String>()
            return list.map { id ->
                val move = HiitMoves.byId[id]
                val quiet = move?.quiet ?: return@map id
                swaps.getOrPut(id) {
                    val others = HiitMoves.all.filter { !it.jump && !it.needsWall && it.zone == move.zone }.sortedBy { kotlin.math.abs(it.level - move.level) }.map { it.id }
                    ((listOf(quiet) + others).firstOrNull { it !in used } ?: quiet).also { used += it }
                }
            }
        }
    }
}

/** Mitgelieferte Workouts. Eine bestehende id bleibt, der Inhalt darf sich ändern. */
object HiitWorkouts {
    private fun w(id: String, name: String, level: Intensity, work: Int, rest: Int, rounds: Int, exercises: String) =
        HiitWorkout(id, name, exercises.split(' '), work, rest, rounds, level)

    val all: List<HiitWorkout> = listOf(
        w("fuenf_vor_zwoelf", "Fünf vor zwölf", Intensity.LOCKER, 45, 15, 1, "marschieren kniebeuge_kg liegestuetz_knie ausfallschritt_rueck plank"),
        w(
            "erste_nacht", "Erste Nacht", Intensity.LOCKER, 30, 30, 1,
            "marschieren sumo_kg seil_klettern ausfallschritt_rueck liegestuetz_knie kniebeuge_knieheben glute_bridge knie_ellenbogen bird_dog plank",
        ),
        w(
            "leise_sohlen", "Leise Sohlen", Intensity.MITTEL, 35, 25, 1,
            "seil_klettern kniebeuge_seitschritt walkouts ausfallschritt_seite schultertippen boxhocke baerengang ausfallschritt_boxen burpee_ruhig " +
                "sumo_kg bergsteiger kniebeuge_knieheben fahrrad_crunch glute_bridge plank",
        ),
        w("mitternacht", "Mitternacht", Intensity.MITTEL, 40, 20, 3, "bergsteiger froschsprung skater baerengang boxhocke ausfallsprung"),
        w(
            "kernschatten", "Kernschatten", Intensity.MITTEL, 30, 30, 2,
            "bergsteiger fahrrad_crunch schultertippen flutter_kicks plank_jacks sprinter_situp bergsteiger_diagonal plank",
        ),
        w(
            "grablaeufer", "Grabläufer", Intensity.MITTEL, 40, 20, 2,
            "kniebeuge_kg skater ausfallschritt_rueck squat_jacks ausfallschritt_seite ausfallsprung sumo_kg wandsitz",
        ),
        w(
            "blutrausch", "Blutrausch", Intensity.HART, 40, 20, 1,
            "hampelmann burpees ausfallsprung bergsteiger froschsprung liegestuetz skater plank_jacks high_knees hocksprung baerengang kniebeugensprung " +
                "bergsteiger_breit air_jacks schultertippen seitspruenge liegestuetz_explosiv squat_jacks sprint_shuffle burpees",
        ),
    )
}
