package com.programmersbox.animeworldtv.settings

import android.content.Context
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import java.lang.reflect.Proxy

/** For what only reads. Not signed in. */
internal fun testFavorites(itemDao: ItemDao, sources: SourceRepository, context: Context) = FavoritesRepository(
    dao = itemDao,
    systemAlerter = SystemAlerter(itemDao, context, "tv"),
    authManager = Proxy.newProxyInstance(AuthManager::class.java.classLoader, arrayOf(AuthManager::class.java)) { _, method, _ ->
        error(method.name)
    } as AuthManager,
    sourceRepository = sources,
)
