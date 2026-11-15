package nl.haddem.financetracker.data

import androidx.room.withTransaction

/** Acties voor "Te categoriseren", regels en de afrondingsinstelling. */
class Categorizer(private val db: AppDatabase) {
    private val transactions = db.transactionDao()
    private val categories = db.categoryDao()
    private val rules = db.ruleDao()
    private val settings = db.roundUpSettingDao()

    /**
     * Wijs één categorie toe aan alle gekozen transacties. Met [remember] wordt per
     * winkel een actieve regel gemaakt, zodat de Pi dit voortaan zelf kan doen. Bestaat er al
     * een regel voor die winkel, dan wordt die bijgewerkt (zelfde uid) en worden eventuele
     * andere regels voor dezelfde winkel uitgezet.
     */
    suspend fun categorize(uids: List<String>, categoryUid: String, remember: Boolean = false) = db.withTransaction {
        val category = categories.getByUid(categoryUid)?.takeIf { !it.deleted } ?: return@withTransaction
        val selected = transactions.getByUids(uids).filter { !it.deleted }
        selected.forEach {
            transactions.insert(
                it.copy(status = STATUS_OK, categoryUid = category.uid, category = category.name, dirty = true)
            )
        }
        if (remember) {
            selected.filter { !it.merchant.isNullOrBlank() }.distinctBy { it.merchant!!.trim() }.forEach { t ->
                val merchant = t.merchant!!.trim()
                val isIncome = ruleDirection(category, t.isIncome)
                // Per richting: een opname "onthouden" laat de inlegregel voor dezelfde naam staan.
                val existing = rules.getByMerchant(merchant).filter { it.isIncome == isIncome }
                val keep = existing.firstOrNull()
                rules.upsert(
                    keep?.copy(categoryUid = category.uid, isIncome = isIncome, state = RULE_ACTIVE, dirty = true)
                        ?: Rule(categoryUid = category.uid, isIncome = isIncome, merchant = merchant, state = RULE_ACTIVE)
                )
                existing.drop(1).filter { it.state != RULE_REJECTED }.forEach {
                    rules.upsert(it.copy(state = RULE_REJECTED, dirty = true))
                }
            }
        }
    }

    /** "Alles met suggestie bevestigen": alleen transacties met een bestaande voorgestelde categorie. */
    suspend fun confirmAllSuggestions(toCategorize: List<Transaction>): Int {
        var count = 0
        toCategorize.filter { it.needsCategory }.groupBy { it.suggestedCategoryUid }.forEach { (suggested, list) ->
            if (suggested != null && categories.getByUid(suggested)?.deleted == false) {
                categorize(list.map { it.uid }, suggested)
                count += list.size
            }
        }
        return count
    }

    suspend fun setRuleState(rule: Rule, state: String) {
        val current = rules.getByUid(rule.uid) ?: return
        rules.upsert(current.copy(state = state, dirty = true))
    }

    /** Andere categorie voor een bestaande regel; zelfde uid, zodat de Pi een update krijgt. */
    suspend fun updateRuleCategory(rule: Rule, categoryUid: String) = db.withTransaction {
        val category = categories.getByUid(categoryUid)?.takeIf { !it.deleted } ?: return@withTransaction
        val current = rules.getByUid(rule.uid) ?: return@withTransaction
        rules.upsert(current.copy(categoryUid = category.uid, isIncome = ruleDirection(category, current.isIncome), dirty = true))
    }

    /** "Eigen rekening" en "Sparen & Beleggen" kunnen beide kanten op; dan blijft de richting van de transactie/regel staan. */
    private fun ruleDirection(category: Category, current: Boolean) =
        if (isBothWaysName(category.name)) current else category.isIncome

    /** "T212-uitgaven altijd afronden": geldt voor nieuwe T212-transacties (de Pi rekent af). */
    suspend fun setRoundUp(enabled: Boolean, step: Long = DEFAULT_ROUND_UP_STEP) = db.withTransaction {
        val savings = categories.findActive(SAVINGS_CATEGORY_NAME, false)
        val existing = settings.getByUid(ROUND_UP_SETTING_UID)
        settings.upsert(
            existing?.copy(
                enabled = enabled, step = step,
                savingsCategoryUid = existing.savingsCategoryUid ?: savings?.uid,
                deleted = false, dirty = true
            ) ?: RoundUpSetting(enabled = enabled, step = step, savingsCategoryUid = savings?.uid)
        )
    }

    /** Winkelnamen uit een T212-CSV toepassen op de gekoppelde transacties. */
    suspend fun applyMerchants(matches: List<T212Csv.Match>) = db.withTransaction {
        matches.forEach { m ->
            val current = transactions.getByUid(m.transaction.uid) ?: return@forEach
            if (current.merchant != m.line.merchant) {
                transactions.insert(current.copy(merchant = m.line.merchant, dirty = true))
            }
        }
    }
}
