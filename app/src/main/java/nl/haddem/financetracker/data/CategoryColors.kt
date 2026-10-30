package nl.haddem.financetracker.data

/**
 * Voorgedefinieerde kleuren voor categorieën (ARGB Int, geschikt voor Room + Compose Color).
 * Ruim genoeg voor 20+ uitgavencategorieën; tinten blijven leesbaar op donker/AMOLED.
 */
object CategoryColors {
    val palette: List<Int> = listOf(
        // Rood / roze
        0xFFEF5350.toInt(), // rood
        0xFFE53935.toInt(), // dieprood
        0xFFEC407A.toInt(), // roze
        0xFFF06292.toInt(), // lichtroze
        0xFFD81B60.toInt(), // magenta
        // Paars
        0xFFAB47BC.toInt(), // paars
        0xFF7E57C2.toInt(), // diep paars
        0xFF9575CD.toInt(), // lavendel
        0xFF8E24AA.toInt(), // violet
        // Blauw
        0xFF5C6BC0.toInt(), // indigo
        0xFF42A5F5.toInt(), // blauw
        0xFF1E88E5.toInt(), // middenblauw
        0xFF29B6F6.toInt(), // lichtblauw
        0xFF039BE5.toInt(), // helderblauw
        0xFF26C6DA.toInt(), // cyaan
        0xFF00ACC1.toInt(), // diepcyaan
        // Groen / teal
        0xFF26A69A.toInt(), // teal
        0xFF00897B.toInt(), // diepteal
        0xFF66BB6A.toInt(), // groen
        0xFF43A047.toInt(), // middengroen
        0xFF9CCC65.toInt(), // lichtgroen
        0xFF7CB342.toInt(), // appelgroen
        0xFFD4E157.toInt(), // limoen
        // Geel / oranje
        0xFFFFEE58.toInt(), // geel
        0xFFFDD835.toInt(), // goudgeel
        0xFFFFCA28.toInt(), // amber
        0xFFFFB300.toInt(), // goud
        0xFFFFA726.toInt(), // oranje
        0xFFFB8C00.toInt(), // dieporanje
        0xFFFF7043.toInt(), // coral
        0xFFF4511E.toInt(), // oranje-rood
        // Neutraal / aardetinten
        0xFF8D6E63.toInt(), // bruin
        0xFFA1887F.toInt(), // lichtbruin
        0xFF78909C.toInt(), // blauwgrijs
        0xFF546E7A.toInt(), // steengrijs
        0xFF90A4AE.toInt()  // zilvergrijs
    )

    fun defaultForName(name: String): Int {
        val known = mapOf(
            "Boodschappen" to 0xFF66BB6A.toInt(),
            "Huur / Hypotheek" to 0xFF5C6BC0.toInt(),
            "Vervoer" to 0xFF42A5F5.toInt(),
            "Abonnementen" to 0xFFAB47BC.toInt(),
            "Eten & Drinken" to 0xFFFFA726.toInt(),
            "Gezondheid" to 0xFFEC407A.toInt(),
            "Entertainment" to 0xFF7E57C2.toInt(),
            "Kleding" to 0xFF26C6DA.toInt(),
            "Cadeaus" to 0xFFEF5350.toInt(),
            "Sparen & Beleggen" to 0xFF26A69A.toInt(),
            "Overig" to 0xFF78909C.toInt(),
            "Salaris" to 0xFF66BB6A.toInt(),
            "Freelance" to 0xFF42A5F5.toInt(),
            "Terugbetaling" to 0xFF26C6DA.toInt(),
            "Cadeau" to 0xFFEC407A.toInt(),
            "Rente / Dividend" to 0xFFFFCA28.toInt()
        )
        return known[name] ?: palette[kotlin.math.abs(name.hashCode()) % palette.size]
    }

    fun nextUnused(used: Collection<Int>): Int {
        val unused = palette.firstOrNull { it !in used }
        return unused ?: palette[used.size % palette.size]
    }
}
