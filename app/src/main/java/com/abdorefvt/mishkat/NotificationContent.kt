package com.abdorefvt.mishkat

/**
 * Notification text catalogue.
 * Hadith excerpts are preserved verbatim as supplied by the user, including the
 * intentionally incomplete second excerpt. The prophetic attribution is added
 * by NotificationAlarmReceiver before each hadith notification.
 */
object NotificationContent {
    // The exact 41-item list is required here. Do not substitute a different list.
    val verses: List<String> = emptyList()

    val hadiths: List<String> = listOf(
        "إنما الأعمال بالنيات، وإنما لكل امرئ ما نوى.",
        "من نفّس عن مؤمن كربة من كرب الدنيا، نفّس الله عنه كربة",
        "ذاق طعم الإيمان من رضي بالله ربًّا، وبالإسلام دينًا، وبمحمد رسولًا.",
        "من يرد الله به خيرًا يفقهه في الدين.",
        "من قال سبحان الله وبحمده في يوم مائة مرة، حُطّت خطاياه وإن كانت مثل زبد البحر.",
        "من يسّر على معسر، يسّر الله عليه في الدنيا والآخرة.",
        "إن الله يحب أن يرى أثر نعمته على عبده.",
        "إنما الصبر عند الصدمة الأولى.",
        "المسلم من سلم المسلمون من لسانه ويده، والمهاجر من هجر ما نَهى الله عنه.",
        "الله في عون العبد ما كان العبد في عون أخيه."
    )

    // Ten concise adhkar prepared for the rotation; these were not supplied as a fixed user-authored list.
    val adhkar: List<String> = listOf(
        "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ",
        "سُبْحَانَ اللَّهِ الْعَظِيمِ",
        "لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ",
        "أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ",
        "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ",
        "سُبْحَانَ اللَّهِ، وَالْحَمْدُ لِلَّهِ، وَلَا إِلَٰهَ إِلَّا اللَّهُ، وَاللَّهُ أَكْبَرُ",
        "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَىٰ نَبِيِّنَا مُحَمَّدٍ",
        "حَسْبِيَ اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ، عَلَيْهِ تَوَكَّلْتُ، وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ",
        "رَبِّ اغْفِرْ لِي وَتُبْ عَلَيَّ، إِنَّكَ أَنْتَ التَّوَّابُ الرَّحِيمُ",
        "اللَّهُمَّ إِنَّكَ عَفُوٌّ تُحِبُّ الْعَفْوَ فَاعْفُ عَنِّي"
    )

    val isReady: Boolean
        get() = verses.size == 41 && hadiths.size == 10 && adhkar.size == 10
}
