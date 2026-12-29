package com.programmersbox.kmpuiviews.presentation.settings.lists

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.isLocked
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoods
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

class OtakuListViewModel(
    listDao: ListDao,
    listMoods: ListMoodRepository,
    private val features: PlatformFeatures = platformFeatures,
) : ViewModel() {
    val customLists = mutableStateListOf<CustomList>()

    /** list uuid → pinned and from-title moods, for the cards. */
    val moods: StateFlow<Map<String, ListMoods>> = listMoods.lists
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        listDao
            .getAllLists()
            .onEach {
                customLists.clear()
                customLists.addAll(it)
            }
            .launchIn(viewModelScope)
    }

    /** Opens [list] through [navigate], after [authenticate] succeeds when the list is locked on this device. */
    fun open(list: CustomList, authenticate: (onSuccess: () -> Unit) -> Unit, navigate: (CustomList) -> Unit) {
        if (list.item.isLocked(features)) authenticate { navigate(list) } else navigate(list)
    }
}
