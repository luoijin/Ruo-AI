package io.luoijin.ruo.data

import androidx.annotation.StringRes
import io.luoijin.ruo.R

enum class AiLanguageOption(
    val code: String,
    @StringRes val labelRes: Int,
) {
    AUTO("auto", R.string.lang_auto),
    EN("en", R.string.lang_english),
    FILIPINO("tl-PH", R.string.lang_filipino),
    TAGLISH("taglish", R.string.lang_taglish),
    CEBUANO("ceb", R.string.lang_cebuano),
    BISAYA_ENGLISH("ceb-en", R.string.lang_bisaya_english),
    ;

    companion object {
        fun fromCode(code: String?): AiLanguageOption = when (code?.trim()?.lowercase()) {
            "en", "english" -> EN
            "tl", "tl-ph", "fil", "filipino", "tagalog" -> FILIPINO
            "taglish" -> TAGLISH
            "ceb", "cebuano", "bisaya", "binisaya" -> CEBUANO
            "ceb-en", "bisaya-english", "bislish" -> BISAYA_ENGLISH
            else -> AUTO
        }
    }
}

enum class UiLanguageOption(
    val code: String,
    @StringRes val labelRes: Int,
) {
    EN("en", R.string.ui_lang_english),
    FIL("fil", R.string.ui_lang_filipino),
    ;

    companion object {
        fun fromCode(code: String?): UiLanguageOption = when (code?.trim()?.lowercase()) {
            "fil", "tl", "tl-ph" -> FIL
            else -> EN
        }
    }
}
