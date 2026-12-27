package com.programmersbox.animeworldtv.titles

import android.content.Context
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.ListRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.lang.reflect.Proxy

/** The user's lists in memory, behind the real repository. Not signed in. */
class TestLists(context: Context) {
    val all = MutableStateFlow(emptyList<CustomList>())

    private val dao = proxy<ListDao> { method, args ->
        when (method) {
            "getAllLists" -> all
            "createList" -> 1L.also { all.update { listOf(CustomList(args[0] as CustomListItem, emptyList())) + it } }
            "addToList" -> add(args.take(6).map { it as String })
            "removeItem" -> all.update { lists -> lists.map { it.copy(list = it.list - args[0] as CustomListInfo) } }
            else -> error(method)
        }
    }

    val repository = ListRepository(
        listDao = dao,
        systemAlerter = SystemAlerter(proxy { method, _ -> error(method) }, context, "tv"),
        authManager = proxy { method, _ -> if (method == "isLoggedIn") false else error(method) },
    )

    fun put(name: String, vararg urls: String, locked: Boolean = false) {
        val item = CustomListItem(uuid = name, name = name, useBiometric = locked)
        val titles = urls.map { CustomListInfo(uuid = name, title = it, description = "", url = it, imageUrl = "", source = "hoshi") }
        all.update { it + CustomList(item, titles) }
    }

    /** The URLs in the list called [name]. */
    fun urls(name: String) = all.value.single { it.item.name == name }.list.map { it.url }

    // As in the database, a list that changed comes first
    private fun add(values: List<String>): Boolean {
        val (uuid, title, description, url, imageUrl) = values
        val list = all.value.find { it.item.uuid == uuid } ?: return false
        if (list.list.any { it.url == url }) return false
        val info = CustomListInfo(
            uuid = uuid, title = title, description = description, url = url, imageUrl = imageUrl, source = values[5],
        )
        all.update { lists -> listOf(list.copy(list = list.list + info)) + (lists - list) }
        return true
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            // Compose compares what it remembers
            if (method.name == "equals") self === args[0] else answer(method.name, args ?: emptyArray())
        } as T
}
