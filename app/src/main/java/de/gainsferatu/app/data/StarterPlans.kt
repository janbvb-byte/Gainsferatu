package de.gainsferatu.app.data

/** Drei Pläne zum Loslegen. Alle lassen sich ändern oder löschen. */
object StarterPlans {
    private fun i(id: String, sets: Int, min: Int, max: Int, rest: Int) =
        PlanItem(exerciseId = id, sets = sets, repMin = min, repMax = max, restSec = rest, ownRest = false)

    fun create(): List<Plan> = listOf(
        Plan(
            name = "Push Pull Beine",
            days = listOf(
                PlanDay(
                    name = "Push A",
                    items = listOf(
                        i("bankdruecken", 4, 6, 8, 150), i("schraegbank_kh", 3, 8, 10, 120),
                        i("schulterdruecken_lh", 3, 8, 10, 120), i("seitheben_kh", 3, 12, 15, 75),
                        i("trizeps_kabel", 3, 10, 12, 75),
                    ),
                ),
                PlanDay(
                    name = "Pull A",
                    items = listOf(
                        i("klimmzug", 3, 6, 10, 150), i("rudern_lh", 4, 6, 8, 150),
                        i("latzug", 3, 8, 12, 120), i("face_pull", 3, 12, 15, 75),
                        i("curls_kh", 3, 8, 12, 75), i("hammercurls", 2, 10, 12, 75),
                    ),
                ),
                PlanDay(
                    name = "Beine A",
                    items = listOf(
                        i("kniebeuge", 4, 6, 8, 180), i("rumaen_kreuzheben", 3, 8, 10, 150),
                        i("beinpresse", 3, 10, 12, 120), i("beinbeuger_liegend", 3, 10, 12, 90),
                        i("wadenheben_stehend", 3, 10, 15, 75),
                    ),
                ),
                PlanDay(
                    name = "Push B",
                    items = listOf(
                        i("schulterdruecken_kh", 4, 8, 10, 120), i("bankdruecken_kh", 3, 8, 10, 120),
                        i("butterfly", 3, 10, 15, 90), i("seitheben_kabel", 3, 12, 15, 75),
                        i("trizeps_ueberkopf", 3, 10, 12, 75),
                    ),
                ),
                PlanDay(
                    name = "Pull B",
                    items = listOf(
                        i("kreuzheben", 3, 4, 6, 180), i("rudern_kabel", 3, 8, 12, 120),
                        i("latzug_eng", 3, 8, 12, 120), i("reverse_butterfly", 3, 12, 15, 75),
                        i("curls_sz", 3, 8, 12, 75),
                    ),
                ),
                PlanDay(
                    name = "Beine B",
                    items = listOf(
                        i("frontkniebeuge", 3, 6, 8, 180), i("hueftheben", 3, 8, 10, 150),
                        i("bulgarische", 3, 8, 12, 120), i("beinstrecker", 3, 10, 15, 90),
                        i("wadenheben_sitzend", 3, 12, 15, 75), i("beinheben_haengend", 3, 8, 15, 75),
                    ),
                ),
            ),
        ),
        Plan(
            name = "Ganzkörper",
            loadWeeks = 5,
            days = listOf(
                PlanDay(
                    name = "Ganzkörper A",
                    items = listOf(
                        i("kniebeuge", 3, 6, 8, 180), i("bankdruecken", 3, 6, 8, 150),
                        i("rudern_lh", 3, 8, 10, 120), i("seitheben_kh", 2, 12, 15, 75),
                        i("plank", 3, 30, 60, 60),
                    ),
                ),
                PlanDay(
                    name = "Ganzkörper B",
                    items = listOf(
                        i("kreuzheben", 3, 4, 6, 180), i("schulterdruecken_lh", 3, 6, 8, 150),
                        i("latzug", 3, 8, 12, 120), i("curls_kh", 2, 10, 12, 75),
                        i("wadenheben_stehend", 3, 10, 15, 75),
                    ),
                ),
                PlanDay(
                    name = "Ganzkörper C",
                    items = listOf(
                        i("beinpresse", 3, 8, 12, 150), i("schraegbank_kh", 3, 8, 10, 120),
                        i("rudern_kabel", 3, 8, 12, 120), i("rumaen_kreuzheben", 3, 8, 10, 150),
                        i("trizeps_kabel", 2, 10, 12, 75),
                    ),
                ),
            ),
        ),
        Plan(
            name = "Hotelzimmer",
            days = listOf(
                PlanDay(
                    name = "Drücken",
                    items = listOf(
                        i("liegestuetz", 4, 8, 20, 90), i("pike_liegestuetz", 3, 6, 12, 90),
                        i("liegestuetz_eng", 3, 6, 15, 90), i("plank", 3, 30, 60, 60),
                    ),
                ),
                PlanDay(
                    name = "Beine",
                    items = listOf(
                        i("kniebeuge_kg", 4, 15, 30, 90), i("ausfallschritt_kg", 3, 10, 20, 90),
                        i("glute_bridge", 3, 12, 25, 75), i("wadenheben_kg", 3, 15, 30, 60),
                    ),
                ),
                PlanDay(
                    name = "Rumpf",
                    items = listOf(
                        i("crunch", 3, 12, 25, 60), i("seitstuetz", 3, 20, 45, 60),
                        i("superman", 3, 10, 20, 60), i("beinheben_liegend", 3, 8, 15, 60),
                    ),
                ),
                PlanDay(
                    name = "Ganzkörper",
                    items = listOf(
                        i("burpees", 3, 8, 15, 90), i("liegestuetz", 3, 8, 20, 90),
                        i("kniebeugensprung", 3, 10, 20, 90), i("bergsteiger", 3, 20, 40, 60),
                    ),
                ),
            ),
        ),
    )
}
