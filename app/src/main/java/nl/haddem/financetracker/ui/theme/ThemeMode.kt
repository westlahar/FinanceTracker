package nl.haddem.financetracker.ui.theme

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED;

    val labelNl: String
        get() = when (this) {
            SYSTEM -> "Systeem"
            LIGHT -> "Licht"
            DARK -> "Donker"
            AMOLED -> "AMOLED"
        }

    val descriptionNl: String
        get() = when (this) {
            SYSTEM -> "Volgt de instelling van je telefoon"
            LIGHT -> "Altijd lichte weergave"
            DARK -> "Standaard donker thema"
            AMOLED -> "Puur zwart — zuiniger op OLED-schermen"
        }

    companion object {
        fun fromPrefs(value: String?): ThemeMode =
            entries.find { it.name == value } ?: SYSTEM
    }
}
