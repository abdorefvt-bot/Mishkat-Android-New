package com.abdorefvt.mishkat

/**
 * The rotation engine expects the exact user-supplied texts.
 * Do not replace these collections with generated or paraphrased religious text.
 * Populate verbatim: 41 Quran excerpts, 10 hadiths, and 10 adhkar.
 */
object NotificationContent {
    val verses: List<String> = emptyList()
    val hadiths: List<String> = emptyList()
    val adhkar: List<String> = emptyList()

    val isReady: Boolean
        get() = verses.size == 41 && hadiths.size == 10 && adhkar.size == 10
}
