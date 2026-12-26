package de.gainsferatu.app.domain

import de.gainsferatu.app.data.Catalog
import de.gainsferatu.app.data.Equipment
import de.gainsferatu.app.data.Exercise
import de.gainsferatu.app.data.Load
import de.gainsferatu.app.data.Muscle
import de.gainsferatu.app.data.load

/** Ergebnis der Suche. Ein neuer Eintrag hat noch keine Kennung und wird erst beim Speichern angelegt. */
data class Match(val exercise: Exercise, val certain: Boolean) {
    val isNew: Boolean get() = exercise.id.isEmpty()
}

/** Ordnet Übungsnamen aus fremden Plänen, deutsch oder englisch, den eigenen Übungen zu. */
object ExerciseMatcher {
    /** Gleiche Bewegung mit verschiedenen Geräten. Vorn steht die übliche Variante, wenn kein Gerät genannt ist. */
    private class Movement(val ids: List<String>, val names: List<String>)

    private fun move(ids: String, names: String) = Movement(ids.split(' '), names.split('|'))

    private val movements = listOf(
        move("bankdruecken bankdruecken_kh brustpresse", "bankdrücken|flachbankdrücken|bench press|flat bench press|chest press|brustpresse|brustdrücken"),
        move("brustpresse", "iso lateral chest press"),
        move("butterfly", "butterfly pec deck"),
        move("kabelzug_brust", "cable fly crossovers|low cable fly crossovers|seated chest flys"),
        move("schraegbank_lh schraegbank_kh", "schrägbankdrücken|schrägbank|incline bench press|incline press|incline chest press"),
        move("negativbank", "negativbankdrücken|decline bench press|decline press"),
        move("fliegende butterfly kabelzug_brust", "fliegende|flys|flyes|fly|chest fly|chest flys|butterfly|butterflys|pec deck|kabelzug über kreuz|crossover|crossovers"),
        move("liegestuetz", "liegestütz|liegestütze|push up|push ups|pushups"),
        move("liegestuetz_eng", "enger liegestütz|enge liegestütze|diamond push ups|close grip push ups"),
        move("pike_liegestuetz", "pike liegestütz|pike push ups"),
        move("dips", "dips|dip|dips mit unterstützung|chest dips|barrenstütz|triceps dips|chest dip|triceps dip"),
        move("bankdips", "bankdips|bench dips|bench dip"),
        move("schulterdruecken_lh schulterdruecken_kh schulterpresse", "schulterdrücken|schulterpresse|shoulder press|seated shoulder press|standing shoulder press|overhead press|military press|schulterdrücken sitzend|schulterdrücken im sitzen|schulterdrücken im stehen|schulterdrücken stehend|überkopfdrücken|seated overhead press"),
        move("arnold_press", "arnold press|arnold presses|arnolddrücken"),
        move("seitheben_kh seitheben_kabel", "seitheben|seitliches heben|lateral raise|lateral raises|side raises|seitheben stehend|seitheben sitzend|single arm lateral raise"),
        move("frontheben", "frontheben|front raise|front raises"),
        move("fliegende_vorgebeugt reverse_butterfly", "vorgebeugtes seitheben|reverse butterfly|butterfly reverse|reverse fly|reverse flys|reverse flyes|bent over reverse flys|rear delt fly|rear delt flys|bent over lateral raises|rear delt reverse fly"),
        move("fliegende_schraeg_reverse", "reverse flys schrägbank|incline reverse flys|incline reverse fly|reverse flys auf der schrägbank|schrägbank reverse flys|butterfly reverse schrägbank"),
        move("face_pull", "face pull|face pulls"),
        move("rudern_aufrecht", "aufrechtes rudern|rudern aufrecht|upright row|upright rows"),
        move("shrugs shrugs_lh", "shrugs|shrug|schulterheben|nackenheben|nackenziehen"),
        move("klimmzug", "klimmzüge|klimmzug|klimmzüge mit unterstützung|klimmzüge mit unterstützung weit mit obergriff|klimmzüge weit mit obergriff|pull up|pull ups|pullups|wide grip pull ups|wide pull up"),
        move("chin_up", "klimmzüge im untergriff|klimmzüge untergriff|chin up|chin ups|chinups"),
        move("latzug", "latzug|latziehen|lat pulldown|lat pulldowns|pulldown|pulldowns|latzug breit|latzug zur brust"),
        move("latzug_eng", "latzug eng|enger latzug|close grip lat pulldown|close grip pulldowns|lat pulldowns with narrow grip"),
        move("ueberzug_kh ueberzug_kabel", "überzug|überzüge|pullover|pullovers|straight arm pulldown|straight arm pulldowns"),
        move("ueberzug_kabel", "straight arm lat pulldown|rope straight arm pulldown"),
        move("rudern_geraet", "iso lateral row"),
        move("rudern_lh", "rudern vorgebeugt|vorgebeugtes rudern|bent over row|bent over rows|rudern im obergriff|pendlay row|pendlay rows"),
        move("rudern_untergriff", "rudern im untergriff|vorgebeugtes rudern im untergriff|vorgebeugtes rudern mit untergriff|bent over rows reverse grip|bent over rows with reverse grip|reverse grip rows|yates row"),
        move("rudern_kh", "rudern einarmig|einarmiges rudern|one arm row|one arm rows|single arm row|single arm rows|kurzhantelrudern"),
        move("rudern_kabel rudern_geraet rudern_lh rudern_kh", "rudern|row|rows|seated row|seated rows|rudern sitzend|sitzendes rudern|rudermaschine sitzend|kabelrudern|rows with wide neutral grip|rudern weit mit neutralgriff|rudern eng mit neutralgriff|rudern weit|rudern eng|rudern im sitzen|rows with narrow neutral grip|rudern mit weitem neutralem griff|rudern im weiten neutralgriff|rudern enger griff|seated cable row|seated cable row v grip|seated cable row bar grip|seated cable row bar wide grip"),
        move("t_bar", "t bar rudern|t bar row|t bar rows"),
        move("kreuzheben", "kreuzheben|deadlift|deadlifts|conventional deadlift"),
        move("sumo_kreuzheben", "sumo kreuzheben|sumo deadlift|sumo deadlifts"),
        move("rumaen_kreuzheben rumaen_kh", "rumänisches kreuzheben|romanian deadlift|romanian deadlifts|rdl|gestrecktes kreuzheben|stiff leg deadlift|stiff leg deadlifts|straight leg deadlift"),
        move("rueckenstrecker", "rückenstrecker|hyperextension|hyperextensions|back extension|back extensions|back extension hyperextension|back extension weighted hyperextension"),
        move("superman", "superman"),
        move("good_morning", "good morning|good mornings"),
        move("curls_kh curls_lh curls_sz kabelcurls", "bizepscurls|bizeps curls|curls|curl|bicep curls|biceps curl|biceps curls|twist curls|curls mit drehung nach außen|curls mit drehung|bizepscurls mit drehung|supinating curls|langhantelcurls|kabelcurls|drehcurls|bicep curl"),
        move("schraegbank_curls", "schrägbankcurls|schrägbank curls|curls schrägbank|incline curl|incline curls|incline biceps curls|seated incline curl"),
        move("hammercurls", "hammercurls|hammer curls|hammer curl|cross body hammer curl"),
        move("scottcurls", "scottcurls|scott curls|preacher curl|preacher curls"),
        move("konzentrationscurls", "konzentrationscurls|konzentrations curls|concentration curls|concentration curl"),
        move("handgelenkcurls", "handgelenkcurls|unterarmcurls|wrist curls"),
        move("farmers_walk", "farmers walk|farmers carry"),
        move("trizeps_kabel", "trizepsdrücken|trizepsdrücken am kabel|tricep pushdown|triceps pushdown|triceps pushdowns|trizepsdrücken stehend|triceps rope pushdown|single arm triceps pushdown"),
        move("trizeps_ueberkopf trizeps_kh", "trizeps über kopf|trizepsdrücken über kopf|trizepsstrecken|trizepsstrecken über kopf|überkopf trizepsstrecken|überkopf trizepsdrücken|overhead triceps extension|trizepsdrücken über dem kopf|overhead triceps extensions|triceps extension|triceps extensions"),
        move("french_press", "french press|stirndrücken|stirnpressen|skull crusher|skull crushers|skullcrushers|lying triceps extensions|skullcrusher|lying triceps extension"),
        move("bank_eng", "enges bankdrücken|bankdrücken eng|close grip bench press"),
        move("kickbacks", "kickbacks|trizeps kickbacks|triceps kickbacks|triceps kickback"),
        move("kniebeuge kniebeuge_kg", "kniebeuge|kniebeugen|squat|squats|back squat|back squats|full squat"),
        move("frontkniebeuge", "frontkniebeuge|frontkniebeugen|front squat|front squats"),
        move("goblet", "goblet squat|goblet squats|goblet kniebeuge|goblet kniebeugen"),
        move("goblet_sumo", "sumo goblet squat|sumo goblet squats|sumo squat|sumo squats|sumo kniebeugen|sumo goblet kniebeugen"),
        move("hackenschmidt", "hackenschmidt|hackenschmidt kniebeugen|hack squat|hack squats"),
        move("beinpresse", "beinpresse|leg press|leg presses|beinpressen"),
        move("beinstrecker", "beinstrecker|leg extension|leg extensions|beinstrecken"),
        move("bulgarische", "bulgarische kniebeuge|bulgarische kniebeugen|bulgarian split squat|bulgarian split squats|bulgarian squats"),
        move("ausfallschritt ausfallschritt_kg", "ausfallschritt|ausfallschritte|ausfallschritte nach hinten|ausfallschritte nach vorne|lunge|lunges|walking lunges|split squats|walking lunge|reverse lunge"),
        move("kniebeugensprung", "kniebeugensprung|kniebeugensprünge|sprungkniebeugen|squat jump|squat jumps|jump squat|jump squats"),
        move("sissy_squat", "sissy squat|sissy squats|sissy kniebeugen"),
        move("beinbeuger_liegend", "beinbeuger|beinbeuger liegend|leg curl|leg curls|lying leg curl|lying leg curls"),
        move("beinbeuger_sitzend", "beinbeuger sitzend|seated leg curl|seated leg curls"),
        move("nordic", "nordic curls|nordic hamstring curls"),
        move("hueftheben glute_bridge", "hüftheben|hip thrust|hip thrusts|hüftstoßen"),
        move("glute_bridge", "beckenheben|glute bridge|glute bridges"),
        move("abduktion", "abduktion|abduktoren|hip abduction|hip abductions|abductor machine"),
        move("adduktion", "adduktion|adduktoren|hip adduction|hip adductions|adductor machine"),
        move("glute_kickback", "glute kickback|glute kickbacks|cable kickbacks|kickback am kabel"),
        move("step_up", "step up|step ups"),
        move("wadenheben_stehend wadenheben_lh wadenheben_kg", "wadenheben|wadenheben stehend|stehendes wadenheben|wadenheben im stehen|calf raise|calf raises|standing calf raise|standing calf raises"),
        move("wadenheben_sitzend", "wadenheben sitzend|sitzendes wadenheben|wadenheben im sitzen|seated calf raise|seated calf raises"),
        move("plank", "unterarmstütz|plank|planks"),
        move("seitstuetz", "seitstütz|side plank|side planks"),
        move("crunch kabelcrunch", "crunches|crunch|bauchpresse|kabelcrunch|cable crunches"),
        move("sit_up", "sit up|sit ups|situps"),
        move("reverse_crunch", "reverse crunch|reverse crunches|umgekehrte crunches"),
        move("klappmesser", "klappmesser|jack knife|jack knifes|jackknife|jackknives|v ups"),
        move("beinheben_haengend", "beinheben hängend|hängendes beinheben|hanging leg raise|hanging leg raises|knieheben hängend|hanging knee raises|hanging knee raise"),
        move("beinheben_liegend", "beinheben|beinheben liegend|beinheben auf dem boden|leg raise|leg raises|lying leg raises|lying leg raise"),
        move("russian_twist", "russian twist|russian twists"),
        move("holzhacker", "holzhacker|wood chop|wood chops|woodchoppers"),
        move("ab_wheel", "bauchroller|ab wheel|ab wheel rollout|ab rollouts"),
        move("dead_hang", "aushängen|dead hang|dead hangs|passives hängen"),
        move("kettlebell_swing", "kettlebell swing|kettlebell swings|swings"),
        move("thruster", "thruster|thrusters"),
        move("umsetzen", "umsetzen|clean|cleans|power clean|power cleans"),
        move("burpees", "burpees|burpee"),
        move("bergsteiger", "bergsteiger|mountain climber|mountain climbers"),
        move("hampelmann", "hampelmann|jumping jacks"),
        move("high_knees", "kniehebelauf|high knees"),
        move("wandsitz", "wandsitz|wall sit|wall sits"),
    )

    private val gear = listOf(
        Equipment.BAND to "widerstandsbänder widerstandsband widerstandsbändern band bänder bands resistance fitnessband",
        Equipment.KURZHANTEL to "kurzhantel kurzhanteln kh dumbbell dumbbells db",
        Equipment.LANGHANTEL to "langhantel langhanteln lh barbell bb sz ez trapbar trap hexbar hex stange curlstange bar",
        Equipment.KETTLEBELL to "kettlebell kettlebells kugelhantel",
        Equipment.KABEL to "kabel cable kabelzug seilzug kabelturm",
        Equipment.GERAET to "maschine machine gerät geräte smith multipresse",
        Equipment.KOERPERGEWICHT to "körpergewicht bodyweight eigengewicht",
    ).flatMap { (e, words) -> words.split(' ').map { fold(it) to e } }.toMap()

    private val filler = "am an der die das mit im auf auch with the and on of a in den dem stange bar".split(' ').toSet()

    private fun fold(text: String) = text.lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")

    private fun words(text: String): List<String> = fold(text).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** Wortmenge ohne Füllwörter, damit die Reihenfolge keine Rolle spielt. */
    private fun key(text: String, dropGear: Boolean): Set<String> =
        words(text).filter { it !in filler && !(dropGear && it in gear) }.toSet()

    fun equipment(text: String): Equipment? = words(text).firstNotNullOfOrNull { gear[it] }

    private class Name(val key: Set<String>, val movement: Movement)

    private val full = movements.flatMap { m -> m.names.map { Name(key(it, false), m) } }
    private val bare = movements.flatMap { m -> m.names.map { Name(key(it, true), m) } }.filter { it.key.isNotEmpty() }

    private fun similarity(a: Set<String>, b: Set<String>): Double = 2.0 * a.count { it in b } / (a.size + b.size)

    fun match(name: String, given: Equipment?, custom: List<Exercise>): Match {
        val clean = name.trim()
        val wanted = given ?: equipment(clean)
        custom.firstOrNull { fold(it.name) == fold(clean) && (given == null || it.equipment == given) }?.let { return Match(it, true) }
        Catalog.all.firstOrNull { fold(it.name) == fold(clean) && (wanted == null || it.equipment == wanted) }?.let { return Match(it, true) }

        val exactKey = key(clean, false)
        val bareKey = key(clean, true)
        full.firstOrNull { it.key == exactKey }?.let { return variant(it.movement, clean, wanted, custom, true) }
        bare.firstOrNull { it.key == bareKey }?.let { return variant(it.movement, clean, wanted, custom, true) }

        val best = bare.maxByOrNull { similarity(it.key, bareKey) }
        if (best != null && similarity(best.key, bareKey) >= 0.75) return variant(best.movement, clean, wanted, custom, false)
        return Match(unknown(clean, wanted), false)
    }

    /** Nimmt die Übung mit dem passenden Gerät oder leitet aus der gleichen Bewegung eine neue ab. */
    private fun variant(m: Movement, name: String, wanted: Equipment?, custom: List<Exercise>, certain: Boolean): Match {
        val options = m.ids.mapNotNull { Catalog.byId[it] }
        val base = options.first()
        if (wanted == null) return Match(base, certain)
        options.firstOrNull { it.equipment == wanted }?.let { return Match(it, certain) }
        // "Maschine" oder "Körpergewicht" steht in anderen Apps oft nur als Platzhalter.
        val vague = wanted == Equipment.GERAET || wanted == Equipment.KOERPERGEWICHT
        if (options.size == 1 && vague) return Match(base, certain)
        val title = "${base.name.substringBefore(" am Kabel").removeSuffix(" Kurzhantel").removeSuffix(" Langhantel")} (${wanted.label})"
        // So hießen sie bis 0.8.1. Schon angelegte Übungen sollen weiter gefunden werden.
        val before = "${base.name.substringBefore(" am Kabel")} (${wanted.label})"
        custom.firstOrNull { it.name == title || it.name == before }?.let { return Match(it, certain) }
        // Die Seiten bleiben, die Zahl der Hanteln richtet sich nach dem Gerät.
        val pair = wanted == Equipment.KURZHANTEL && (base.equipment != Equipment.KURZHANTEL || base.load.perWeight)
        val load = Load.entries.first { it.perWeight == pair && it.perSide == base.load.perSide }
        return Match(base.copy(id = "", ownLoad = load, name = title, equipment = wanted, custom = true, spotter = base.spotter && wanted == Equipment.LANGHANTEL), certain)
    }

    private val muscleWords = listOf(
        "unterarm" to Muscle.UNTERARM,
        "rudern|klimm|latz|ueberzueg" to Muscle.LAT,
        "seitheben" to Muscle.SCHULTER,
        "beinbeug" to Muscle.BEINBEUGER,
        "kreuzheben" to Muscle.GESAESS,
        "brust|chest|bench|bank" to Muscle.BRUST,
        "trizeps|tricep" to Muscle.TRIZEPS,
        "bizeps|bicep|curl" to Muscle.BIZEPS,
        "schulter|shoulder|delt|raise" to Muscle.SCHULTER,
        "waden|calf|calves" to Muscle.WADEN,
        "bauch|ab |abs|core|crunch|sit up" to Muscle.BAUCH,
        "gesaess|glute|hip|huef" to Muscle.GESAESS,
        "beinbeuger|hamstring|leg curl" to Muscle.BEINBEUGER,
        "squat|kniebeug|bein|leg|lunge|quad" to Muscle.QUADRIZEPS,
        "ruecken|rudern|row|pull|lat|back" to Muscle.LAT,
        "nacken|trap|shrug" to Muscle.NACKEN,
        "unterarm|wrist|grip|forearm" to Muscle.UNTERARM,
    )

    private fun unknown(name: String, wanted: Equipment?): Exercise {
        val text = fold(name) + " "
        val muscle = muscleWords.firstOrNull { (words, _) -> words.split('|').any { it in text } }?.second
        return Exercise(
            id = "",
            name = name,
            equipment = wanted ?: Equipment.KURZHANTEL,
            primary = listOf(muscle ?: Muscle.BRUST),
            custom = true,
        )
    }
}
