package com.quran.learnedplayer.data

import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.i18n.tx

object SurahNames {
    private val NAMES = arrayOf(
        "Al-Fatihah", "Al-Baqarah", "Al-Imran", "An-Nisa", "Al-Maidah", "Al-Anam", "Al-Araf", "Al-Anfal",
        "At-Tawbah", "Yunus", "Hud", "Yusuf", "Ar-Raad", "Ibrahim", "Al-Hijr", "An-Nahl", "Al-Isra", "Al-Kahf",
        "Maryam", "Ta-Ha", "Al-Anbiya", "Al-Hajj", "Al-Muminun", "An-Nur", "Al-Furqan", "Ash-Shuara", "An-Naml",
        "Al-Qasas", "Al-Ankabut", "Ar-Rum", "Luqman", "As-Sajdah", "Al-Ahzab", "Saba", "Fatir", "Ya-Sin",
        "As-Saffat", "Sad", "Az-Zumar", "Ghafir", "Fussilat", "Ash-Shura", "Az-Zukhruf", "Ad-Dukhan",
        "Al-Jathiyah", "Al-Ahqaf", "Muhammad", "Al-Fath", "Al-Hujurat", "Qaf", "Adh-Dhariyat", "At-Tur", "An-Najm",
        "Al-Qamar", "Ar-Rahman", "Al-Waqiah", "Al-Hadid", "Al-Mujadila", "Al-Hashr", "Al-Mumtahanah", "As-Saff",
        "Al-Jumuah", "Al-Munafiqun", "At-Taghabun", "At-Talaq", "At-Tahrim", "Al-Mulk", "Al-Qalam", "Al-Haqqah",
        "Al-Maarij", "Nuh", "Al-Jinn", "Al-Muzzammil", "Al-Muddaththir", "Al-Qiyamah", "Al-Insan", "Al-Mursalat",
        "An-Naba", "An-Naziat", "Abasa", "At-Takwir", "Al-Infitar", "Al-Mutaffifin", "Al-Inshiqaq", "Al-Buruj",
        "At-Tariq", "Al-Ala", "Al-Ghashiyah", "Al-Fajr", "Al-Balad", "Ash-Shams", "Al-Layl", "Ad-Duha", "Ash-Sharh",
        "At-Tin", "Al-Alaq", "Al-Qadr", "Al-Bayyinah", "Az-Zalzalah", "Al-Adiyat", "Al-Qariah", "At-Takathur",
        "Al-Asr", "Al-Humazah", "Al-Fil", "Quraysh", "Al-Maun", "Al-Kawthar", "Al-Kafirun", "An-Nasr", "Al-Masad",
        "Al-Ikhlas", "Al-Falaq", "An-Nas",
    )

    /** In Arabic script, for the Urdu and Arabic interfaces (Quran.com's name_arabic). */
    private val ARABIC = arrayOf(
        "الفاتحة", "البقرة", "آل عمران", "النساء", "المائدة", "الأنعام", "الأعراف", "الأنفال",
        "التوبة", "يونس", "هود", "يوسف", "الرعد", "ابراهيم", "الحجر", "النحل",
        "الإسراء", "الكهف", "مريم", "طه", "الأنبياء", "الحج", "المؤمنون", "النور",
        "الفرقان", "الشعراء", "النمل", "القصص", "العنكبوت", "الروم", "لقمان", "السجدة",
        "الأحزاب", "سبإ", "فاطر", "يس", "الصافات", "ص", "الزمر", "غافر",
        "فصلت", "الشورى", "الزخرف", "الدخان", "الجاثية", "الأحقاف", "محمد", "الفتح",
        "الحجرات", "ق", "الذاريات", "الطور", "النجم", "القمر", "الرحمن", "الواقعة",
        "الحديد", "المجادلة", "الحشر", "الممتحنة", "الصف", "الجمعة", "المنافقون", "التغابن",
        "الطلاق", "التحريم", "الملك", "القلم", "الحاقة", "المعارج", "نوح", "الجن",
        "المزمل", "المدثر", "القيامة", "الانسان", "المرسلات", "النبإ", "النازعات", "عبس",
        "التكوير", "الإنفطار", "المطففين", "الإنشقاق", "البروج", "الطارق", "الأعلى", "الغاشية",
        "الفجر", "البلد", "الشمس", "الليل", "الضحى", "الشرح", "التين", "العلق",
        "القدر", "البينة", "الزلزلة", "العاديات", "القارعة", "التكاثر", "العصر", "الهمزة",
        "الفيل", "قريش", "الماعون", "الكوثر", "الكافرون", "النصر", "المسد", "الإخلاص",
        "الفلق", "الناس",
    )

    /** The transliterated name: for parsing refs ("Al-Baqarah 255") and search. */
    fun latin(surah: Int): String = NAMES.getOrElse(surah - 1) { "Surah $surah" }

    /** The name in Arabic script, whatever the interface: for parsing refs. */
    fun arabic(surah: Int): String = ARABIC[surah - 1]

    /** The name to show: in Arabic script when the interface is Urdu or Arabic. */
    fun name(surah: Int): String = if (UiStrings.isRtl) ARABIC.getOrNull(surah - 1) ?: latin(surah) else latin(surah)

    /** What a search for surahs finds: its number, or part of its name in either script. */
    fun matches(surah: Int, query: String): Boolean {
        val q = AyahRef.plain(query).trim()
        if (q.isEmpty() || surah.toString() == q || latin(surah).contains(q, ignoreCase = true)) return true
        val typed = AyahRef.arabicLetters(q).removePrefix("سوره")
        // As typed so far, too: "الب" is on its way to "البقرة".
        return typed.any { it in '\u0621'..'\u06d3' } &&
            (AyahRef.normaliseArabic(arabic(surah)).contains(AyahRef.normaliseArabic(q)) || AyahRef.arabicLetters(arabic(surah)).contains(typed))
    }

    fun label(surah: Int): String = "$surah · ${name(surah)}"

    fun title(surah: Int): String = tx("Surah {0} · {1}", surah, name(surah))

    fun trackTitle(surah: Int, ayah: Int): String = "${title(surah)} · ${tx("Ayah {0}", ayah)}"
}
