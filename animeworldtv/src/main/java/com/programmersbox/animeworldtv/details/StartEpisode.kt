package com.programmersbox.animeworldtv.details

/** The episode that has focus when Details open next. The shared key of that page has no place for it. */
class StartEpisode {
    private var showUrl: String? = null
    private var episodeUrl: String? = null

    /** @param episodeUrl null for the usual first focus */
    fun put(showUrl: String, episodeUrl: String?) {
        this.showUrl = showUrl
        this.episodeUrl = episodeUrl
    }

    /** Only once, so that coming back to the page keeps the focus it had. */
    fun take(showUrl: String): String? = episodeUrl.takeIf { this.showUrl == showUrl }.also { episodeUrl = null }
}
