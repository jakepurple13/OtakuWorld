package com.programmersbox.anime.shared.link

import java.io.File

/** The TVs of this computer, kept in [folder] as [desktopLinkStore] says. Only one for each folder. */
fun desktopLinkedTvs(folder: File): LinkedTvs {
    val store by lazy { desktopLinkStore(folder) }
    return LinkedTvs({ store }, hasFile = File(folder, LINK_FILE)::exists)
}
