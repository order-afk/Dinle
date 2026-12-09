package app.dinle.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.dinle.R

/** v1.1 T1: the three top-level tabs, in bar order. The app opens on [NOW]. */
enum class MainTab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int, val showsMiniPlayer: Boolean) {
    NOW(R.string.tab_now, R.drawable.ic_tab_now, showsMiniPlayer = false),
    LIBRARY(R.string.tab_library, R.drawable.ic_tab_library, showsMiniPlayer = true),
    JOURNAL(R.string.tab_journal, R.drawable.ic_tab_journal, showsMiniPlayer = true),
}
