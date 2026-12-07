package io.luoijin.ruo.data

enum class ThemeMode(val storageKey: String) {
    AUTOMATIC("automatic"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromStorageKey(value: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == value } ?: AUTOMATIC
    }
}
