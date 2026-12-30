package de.gainsferatu.app.health

import androidx.health.connect.client.records.ExerciseSessionRecord as R

/** Trainingsarten aus Health Connect auf Deutsch. */
object WorkoutTypes {
    /** Kürzere Spaziergänge erkennt die Uhr ständig von selbst. */
    private const val WALK_MINUTES = 20

    private val titles = mapOf(
        R.EXERCISE_TYPE_RUNNING to "Lauf",
        R.EXERCISE_TYPE_RUNNING_TREADMILL to "Lauf",
        R.EXERCISE_TYPE_STRENGTH_TRAINING to "Krafttraining",
        R.EXERCISE_TYPE_WEIGHTLIFTING to "Krafttraining",
        R.EXERCISE_TYPE_CALISTHENICS to "Eigengewichtstraining",
        R.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING to "HIIT",
        R.EXERCISE_TYPE_BOOT_CAMP to "Zirkeltraining",
        R.EXERCISE_TYPE_EXERCISE_CLASS to "Kurs",
        R.EXERCISE_TYPE_WALKING to "Gehen",
        R.EXERCISE_TYPE_HIKING to "Wandern",
        R.EXERCISE_TYPE_BIKING to "Radfahren",
        R.EXERCISE_TYPE_BIKING_STATIONARY to "Heimtrainer",
        R.EXERCISE_TYPE_ELLIPTICAL to "Crosstrainer",
        R.EXERCISE_TYPE_ROWING to "Rudern",
        R.EXERCISE_TYPE_ROWING_MACHINE to "Rudergerät",
        R.EXERCISE_TYPE_STAIR_CLIMBING to "Treppensteigen",
        R.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE to "Stepper",
        R.EXERCISE_TYPE_SWIMMING_POOL to "Schwimmen",
        R.EXERCISE_TYPE_SWIMMING_OPEN_WATER to "Freiwasserschwimmen",
        R.EXERCISE_TYPE_YOGA to "Yoga",
        R.EXERCISE_TYPE_PILATES to "Pilates",
        R.EXERCISE_TYPE_STRETCHING to "Dehnen",
        R.EXERCISE_TYPE_DANCING to "Tanzen",
        R.EXERCISE_TYPE_BOXING to "Boxen",
        R.EXERCISE_TYPE_MARTIAL_ARTS to "Kampfsport",
        R.EXERCISE_TYPE_ROCK_CLIMBING to "Klettern",
        R.EXERCISE_TYPE_SOCCER to "Fußball",
        R.EXERCISE_TYPE_BASKETBALL to "Basketball",
        R.EXERCISE_TYPE_VOLLEYBALL to "Volleyball",
        R.EXERCISE_TYPE_HANDBALL to "Handball",
        R.EXERCISE_TYPE_TENNIS to "Tennis",
        R.EXERCISE_TYPE_TABLE_TENNIS to "Tischtennis",
        R.EXERCISE_TYPE_BADMINTON to "Badminton",
        R.EXERCISE_TYPE_SQUASH to "Squash",
        R.EXERCISE_TYPE_GOLF to "Golf",
        R.EXERCISE_TYPE_SKIING to "Ski",
        R.EXERCISE_TYPE_SNOWBOARDING to "Snowboard",
        R.EXERCISE_TYPE_ICE_SKATING to "Eislaufen",
        R.EXERCISE_TYPE_SKATING to "Skaten",
        R.EXERCISE_TYPE_SNOWSHOEING to "Schneeschuhwandern",
        R.EXERCISE_TYPE_ICE_HOCKEY to "Eishockey",
        R.EXERCISE_TYPE_ROLLER_HOCKEY to "Hockey",
        R.EXERCISE_TYPE_FRISBEE_DISC to "Frisbee",
        R.EXERCISE_TYPE_GYMNASTICS to "Turnen",
        R.EXERCISE_TYPE_PADDLING to "Kajak",
        R.EXERCISE_TYPE_SAILING to "Segeln",
        R.EXERCISE_TYPE_SCUBA_DIVING to "Tauchen",
        R.EXERCISE_TYPE_SURFING to "Surfen",
        R.EXERCISE_TYPE_WATER_POLO to "Wasserball",
    )

    /** Unbekannte Arten kommen auch mit, mit dem Namen aus der Uhr-App, falls es einen gibt. */
    fun title(type: Int, given: String? = null): String = titles[type] ?: given?.trim()?.takeIf { it.isNotEmpty() } ?: "Anderes Training"

    fun casual(type: Int, automatic: Boolean, minutes: Long): Boolean = when (type) {
        R.EXERCISE_TYPE_GUIDED_BREATHING -> true
        R.EXERCISE_TYPE_WALKING -> automatic || minutes < WALK_MINUTES
        else -> false
    }
}
