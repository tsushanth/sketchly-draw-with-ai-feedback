package com.kreativekoala.sketchly.billing

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free tier: drawing, the gallery and saving are unlimited; feedback is free for
 * [FREE_DRAWINGS_PER_DAY] different drawings a day. Looking at the same drawing's
 * feedback again doesn't use another one. Premium removes the daily limit.
 */
@Singleton
class FeedbackAllowance @Inject constructor(
    @ApplicationContext context: Context,
    private val billing: BillingManager,
) {
    private val prefs = context.getSharedPreferences("sketchly_feedback_allowance", Context.MODE_PRIVATE)

    private fun today() = LocalDate.now().toString()

    private fun usedToday(): Set<String> =
        if (prefs.getString(KEY_DAY, null) == today()) prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()
        else emptySet()

    fun canAnalyze(drawingId: Long): Boolean =
        billing.isPremium.value || drawingId.toString() in usedToday() || usedToday().size < FREE_DRAWINGS_PER_DAY

    fun remainingToday(): Int = (FREE_DRAWINGS_PER_DAY - usedToday().size).coerceAtLeast(0)

    fun recordUse(drawingId: Long) {
        if (billing.isPremium.value) return
        val ids = usedToday() + drawingId.toString()
        prefs.edit().putString(KEY_DAY, today()).putStringSet(KEY_IDS, ids).apply()
    }

    companion object {
        const val FREE_DRAWINGS_PER_DAY = 5
        private const val KEY_DAY = "day"
        private const val KEY_IDS = "drawing_ids"
    }
}
