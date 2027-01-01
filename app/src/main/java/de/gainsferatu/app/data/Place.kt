package de.gainsferatu.app.data

import kotlinx.serialization.Serializable

/** Was an einem Ort zum Trainieren da ist. Körpergewicht geht immer und steht deshalb nicht dabei. */
enum class Gear(val label: String) {
    LANGHANTEL("Langhantel"),
    KURZHANTEL("Kurzhanteln"),
    KETTLEBELL("Kettlebell"),
    BANK("Bank"),
    GERAET("Geräte"),
    KABEL("Kabelzug"),
    BAND("Bänder"),
    KLIMMZUGSTANGE("Klimmzugstange"),
}

@Serializable
data class Place(val id: String = newId(), val name: String, val gear: Set<Gear>) {
    val gearText: String
        get() = when (gear.size) {
            0 -> "Nur Körpergewicht"
            1 -> "${gear.first().label}, Körpergewicht"
            else -> Gear.entries.filter { it in gear }.joinToString { it.label }
        }

    companion object {
        const val STUDIO = "studio"
        const val HOTEL = "hotel"
        val defaults = listOf(
            Place(STUDIO, "Studio", Gear.entries.toSet()),
            Place("zuhause", "Zuhause", setOf(Gear.KURZHANTEL, Gear.BANK, Gear.BAND)),
            Place(HOTEL, "Hotel", setOf(Gear.BAND)),
        )
    }
}

/** Heute woanders. Gilt nur an diesem Tag und endet mit der Einheit. */
@Serializable
data class Today(
    val day: Long,
    val place: Place,
    /** Von Hand gewählter Ersatz je Planzeile. [SKIP] lässt die Übung aus. */
    val swaps: Map<String, String> = emptyMap(),
) {
    companion object {
        const val SKIP = "-"
    }
}

private val loadIds: Map<Load, Set<String>> = mapOf(
    Load.GESAMT to "trizeps_kh goblet_sumo ueberzug_kh",
    Load.SEITE to "rudern_kh konzentrationscurls seitheben_kabel glute_kickback holzhacker ausfallschritt_kg ausfallschritt_rueck " +
        "ausfallschritt_seite ausfallschritt_boxen ausfallsprung band_donkey_kick band_kickback band_clamshell band_fire_hydrant band_standing_hip_abduction band_dead_bug band_pallof_press band_woodchop",
    Load.HANTEL_SEITE to "bulgarische ausfallschritt step_up",
).mapValues { it.value.split(' ').toSet() }

/** Kurzhanteln gibt es paarweise, außer die Übung steht oben oder heißt einarmig. */
val Exercise.load: Load get() {
    ownLoad?.let { return it }
    loadIds.entries.firstOrNull { id in it.value }?.let { return it.key }
    return when {
        name.contains("einarmig", ignoreCase = true) -> Load.SEITE
        name.contains("einbeinig", ignoreCase = true) -> if (equipment == Equipment.KURZHANTEL) Load.HANTEL_SEITE else Load.SEITE
        equipment == Equipment.KURZHANTEL -> Load.HANTEL
        else -> Load.GESAMT
    }
}

/** Bewegungsrichtung. Ein Ersatz soll dieselbe Bewegung trainieren, nicht nur denselben Muskel. */
enum class Move {
    DRUECKEN, FLIEGENDE, UEBERKOPF, HEBEN, HINTEN, SHRUGS, ZIEHEN, RUDERN, HUEFTBEUGE, CURLS, GRIFF, TRIZEPS,
    KNIEBEUGE, BEINSTRECKEN, BEINBEUGEN, HUEFTE, ABDUKTION, ADDUKTION, WADEN, RUMPF, DREHEN, GANZKOERPER,
}

private val moveIds: Map<Move, String> = mapOf(
    Move.DRUECKEN to "bankdruecken schraegbank_lh negativbank bankdruecken_kh schraegbank_kh brustpresse liegestuetz liegestuetz_eng dips bank_eng band_brustdruecken liegestuetz_knie liegestuetz_explosiv",
    Move.FLIEGENDE to "fliegende butterfly kabelzug_brust",
    Move.UEBERKOPF to "schulterdruecken_lh schulterdruecken_kh arnold_press schulterpresse pike_liegestuetz band_schulterdruecken",
    Move.HEBEN to "seitheben_kh seitheben_kabel frontheben rudern_aufrecht band_seitheben",
    Move.HINTEN to "reverse_butterfly fliegende_vorgebeugt face_pull fliegende_schraeg_reverse band_face_pull band_pull_apart",
    Move.SHRUGS to "shrugs shrugs_lh",
    Move.ZIEHEN to "klimmzug chin_up latzug latzug_eng ueberzug_kabel ueberzug_kh band_lat_pulldown",
    Move.RUDERN to "rudern_lh rudern_kh rudern_kabel rudern_geraet t_bar rudern_untergriff band_row",
    Move.HUEFTBEUGE to "kreuzheben sumo_kreuzheben rumaen_kreuzheben rumaen_kh good_morning kettlebell_swing rueckenstrecker superman bird_dog",
    Move.CURLS to "curls_kh curls_lh curls_sz hammercurls scottcurls kabelcurls konzentrationscurls schraegbank_curls band_curls",
    Move.GRIFF to "handgelenkcurls farmers_walk dead_hang",
    Move.TRIZEPS to "trizeps_kabel trizeps_ueberkopf trizeps_kh french_press kickbacks bankdips band_trizeps",
    Move.KNIEBEUGE to "kniebeuge frontkniebeuge goblet hackenschmidt beinpresse bulgarische ausfallschritt ausfallschritt_kg kniebeuge_kg step_up band_squat goblet_sumo kniebeugensprung wandsitz ausfallschritt_rueck ausfallschritt_seite sumo_kg",
    Move.BEINSTRECKEN to "beinstrecker sissy_squat",
    Move.BEINBEUGEN to "beinbeuger_liegend beinbeuger_sitzend nordic",
    Move.HUEFTE to "hueftheben glute_bridge glute_kickback band_hip_thrust band_glute_bridge band_frog_pump band_kickback band_donkey_kick",
    Move.ABDUKTION to "abduktion band_seated_hip_abduction band_clamshell band_fire_hydrant band_standing_hip_abduction band_lateral_walk band_monster_walk",
    Move.ADDUKTION to "adduktion",
    Move.WADEN to "wadenheben_stehend wadenheben_sitzend wadenheben_kg wadenheben_lh",
    Move.RUMPF to "plank crunch kabelcrunch beinheben_haengend beinheben_liegend ab_wheel sit_up reverse_crunch klappmesser band_dead_bug dead_bug flutter_kicks sprinter_situp",
    Move.DREHEN to "seitstuetz russian_twist holzhacker band_pallof_press band_woodchop fahrrad_crunch",
    Move.GANZKOERPER to "thruster umsetzen burpees bergsteiger hampelmann high_knees " +
        "marschieren kniebeuge_seitschritt kniebeuge_knieheben boxhocke ausfallschritt_boxen knie_ellenbogen " +
        "seil_klettern walkouts schultertippen baerengang burpee_ruhig laufen_stelle laufen_boxen sprint_shuffle " +
        "mumienkicks hampelmann_sprint hasenhuepfer froschsprung ausfallsprung air_jacks skater squat_jacks anfersen " +
        "seilspringen_ohne seitspruenge plank_jacks bergsteiger_diagonal bergsteiger_breit hocksprung donkey_kicks",
)

private val moveOf: Map<String, Move> = moveIds.flatMap { (move, ids) -> ids.split(' ').map { it to move } }.toMap()

/** Eigene Übungen haben keine Bewegungsrichtung, dort entscheidet der Muskel. */
val Exercise.move: Move? get() = moveOf[id]

private fun ids(text: String) = text.split(' ').toSet()

private val needsBench = ids(
    "bankdruecken schraegbank_lh negativbank bank_eng french_press hueftheben bankdruecken_kh schraegbank_kh fliegende bulgarische step_up " +
        "schraegbank_curls ueberzug_kh fliegende_schraeg_reverse band_hip_thrust",
)
private val needsBar = ids("klimmzug chin_up beinheben_haengend dead_hang")
private val needsStation = ids("dips rueckenstrecker nordic ab_wheel t_bar")
private val kettlebellOrDumbbell = ids("goblet farmers_walk goblet_sumo")

/** Lässt sich die Übung mit diesem Equipment ausführen? */
fun Exercise.possibleWith(gear: Set<Gear>): Boolean {
    if (id in kettlebellOrDumbbell) return Gear.KETTLEBELL in gear || Gear.KURZHANTEL in gear
    val own = when (equipment) {
        Equipment.LANGHANTEL -> Gear.LANGHANTEL
        Equipment.KURZHANTEL -> Gear.KURZHANTEL
        Equipment.KETTLEBELL -> Gear.KETTLEBELL
        Equipment.GERAET -> Gear.GERAET
        Equipment.KABEL -> Gear.KABEL
        Equipment.BAND -> Gear.BAND
        Equipment.KOERPERGEWICHT -> null
    }
    return (own == null || own in gear) &&
        (id !in needsBench || Gear.BANK in gear) &&
        (id !in needsBar || Gear.KLIMMZUGSTANGE in gear) &&
        (id !in needsStation || Gear.GERAET in gear)
}
