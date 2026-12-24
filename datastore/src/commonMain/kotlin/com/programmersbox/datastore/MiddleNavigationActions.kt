package com.programmersbox.datastore

/** What the middle button pickers offer. All is left out: its screen is going away. */
val selectableMiddleActions: List<MiddleNavigationAction> = listOf(
    MiddleNavigationAction.Favorites,
    MiddleNavigationAction.Notifications,
    MiddleNavigationAction.Lists,
    MiddleNavigationAction.Search,
    MiddleNavigationAction.Multiple,
)

/**
 * Reads All as Favorites. All is the protobuf zero value, so a saved All and no choice look the same.
 */
fun MiddleNavigationAction.orFavorites(): MiddleNavigationAction =
    if (this == MiddleNavigationAction.All) MiddleNavigationAction.Favorites else this

/** [orFavorites] for the pair. If the other side is already Favorites, All becomes Search instead. */
fun MiddleMultipleActions.withoutAll(): MiddleMultipleActions {
    val start = if (startAction == MiddleNavigationAction.All && endAction == MiddleNavigationAction.Favorites) {
        MiddleNavigationAction.Search
    } else {
        startAction.orFavorites()
    }
    val end = if (endAction == MiddleNavigationAction.All && start == MiddleNavigationAction.Favorites) {
        MiddleNavigationAction.Search
    } else {
        endAction.orFavorites()
    }
    return copy(startAction = start, endAction = end)
}
