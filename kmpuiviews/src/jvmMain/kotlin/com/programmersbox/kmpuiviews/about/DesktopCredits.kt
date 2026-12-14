package com.programmersbox.kmpuiviews.about

import com.mikepenz.aboutlibraries.entity.Developer
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License

private val mpl2 = License(
    name = "Mozilla Public License 2.0",
    url = "https://www.mozilla.org/en-US/MPL/2.0/",
    hash = "MPL-2.0",
)

private val mit = License(
    name = "MIT License",
    url = "https://opensource.org/licenses/MIT",
    hash = "MIT",
)

private val mozilla = Developer(
    name = "Mozilla",
    organisationUrl = "https://github.com/mozilla",
)

/**
 * Credits for what desktop downloads at runtime: the Bergamot engine and the Firefox translation models.
 */
val desktopCredits: List<Library> = listOf(
    Library(
        uniqueId = "mozilla:bergamot-translator",
        artifactVersion = null,
        name = "Bergamot translator",
        description = "Offline translation engine, built from the inference code in mozilla/translations",
        website = "https://github.com/mozilla/translations",
        licenses = setOf(mpl2, mit),
        developers = listOf(mozilla),
        organization = null,
        scm = com.mikepenz.aboutlibraries.entity.Scm(
            url = "https://github.com/mozilla/translations",
            connection = "scm:git:git://github.com/mozilla/translations.git",
            developerConnection = "scm:git:ssh://git@github.com/mozilla/translations.git",
        ),
    ),
    Library(
        uniqueId = "mozilla:firefox-translations-models",
        artifactVersion = null,
        name = "Firefox Translations models",
        description = "Offline translation models, downloaded from Mozilla's Remote Settings",
        website = "https://github.com/mozilla/firefox-translations-models",
        licenses = setOf(mpl2),
        developers = listOf(mozilla),
        organization = null,
        scm = com.mikepenz.aboutlibraries.entity.Scm(
            url = "https://github.com/mozilla/firefox-translations-models",
            connection = "scm:git:git://github.com/mozilla/firefox-translations-models.git",
            developerConnection = "scm:git:ssh://git@github.com/mozilla/firefox-translations-models.git",
        ),
    ),
)
