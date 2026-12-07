package io.luoijin.ruo.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageOptionsTest {
    @Test
    fun aiLanguageFromCodeNormalizesAliases() {
        assertEquals(AiLanguageOption.AUTO, AiLanguageOption.fromCode(null))
        assertEquals(AiLanguageOption.AUTO, AiLanguageOption.fromCode("auto"))
        assertEquals(AiLanguageOption.AUTO, AiLanguageOption.fromCode("unknown"))
        assertEquals(AiLanguageOption.EN, AiLanguageOption.fromCode("en"))
        assertEquals(AiLanguageOption.EN, AiLanguageOption.fromCode("English"))
        assertEquals(AiLanguageOption.FILIPINO, AiLanguageOption.fromCode("tl-PH"))
        assertEquals(AiLanguageOption.FILIPINO, AiLanguageOption.fromCode("fil"))
        assertEquals(AiLanguageOption.TAGLISH, AiLanguageOption.fromCode("taglish"))
        assertEquals(AiLanguageOption.CEBUANO, AiLanguageOption.fromCode("ceb"))
        assertEquals(AiLanguageOption.CEBUANO, AiLanguageOption.fromCode("Bisaya"))
        assertEquals(AiLanguageOption.BISAYA_ENGLISH, AiLanguageOption.fromCode("ceb-en"))
        assertEquals(AiLanguageOption.BISAYA_ENGLISH, AiLanguageOption.fromCode("bislish"))
    }

    @Test
    fun uiLanguageFromCodeNormalizesAliases() {
        assertEquals(UiLanguageOption.EN, UiLanguageOption.fromCode(null))
        assertEquals(UiLanguageOption.EN, UiLanguageOption.fromCode("en"))
        assertEquals(UiLanguageOption.FIL, UiLanguageOption.fromCode("fil"))
        assertEquals(UiLanguageOption.FIL, UiLanguageOption.fromCode("tl-PH"))
    }
}
