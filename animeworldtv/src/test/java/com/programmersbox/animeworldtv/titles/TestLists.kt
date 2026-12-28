package com.programmersbox.animeworldtv.titles

import android.content.Context
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.ListRepository
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.lang.reflect.Proxy

/** For tests without a model. */
fun noListFit() = ListFit(NoAiText, isIncognito = { error("unused") }, suggest = { error("unused") })

/** The user's lists in memory, behind the real repository. Not signed in. */
class TestLists(context: Context) {
    val all = MutableStateFlow(emptyList<CustomList>())

    /** Nothing new can be written. */
    var isFull = false

    val dao = proxy<ListDao> { method, args ->
        when (method) {
            "getAllLists" -> all
            "getCustomListItemFlow" -> all.map { lists -> lists.find { it.item.uuid == args[0] } }
            "getCustomListItem" -> all.value.find { it.item.uuid == args[0] }
            "create" -> all.update { listOf(CustomList(CustomListItem(uuid = args[0] as String, name = args[0] as String), emptyList())) + it }
            "updateFullList" -> (args[0] as CustomListItem).let { item ->
                all.update { lists -> lists.map { if (it.item.uuid == item.uuid) it.copy(item = item) else it } }
            }
            "removeList" -> all.update { lists -> lists.filterNot { it.item.uuid == (args[0] as CustomList).item.uuid } }
            "updateCoverImageUrl" -> all.update { lists ->
                lists.map { if (it.item.uuid == args[0]) it.copy(item = it.item.copy(coverImageUrl = args[1] as String)) else it }
            }
            "addItem" -> all.update { lists ->
                lists.map { if (it.item.uuid == (args[0] as CustomListInfo).uuid) it.copy(list = it.list + args[0] as CustomListInfo) else it }
            }
            "createList" -> if (isFull) throw IOException("disk is full") else 1L.also { all.update { listOf(CustomList(args[0] as CustomListItem, emptyList())) + it } }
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

    /** As when another device locks it. */
    fun lock(name: String) = all.update { lists ->
        lists.map { if (it.item.name == name) it.copy(item = it.item.copy(useBiometric = true)) else it }
    }

    /** As when another device deletes it. */
    fun delete(name: String) = all.update { lists -> lists.filterNot { it.item.name == name } }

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
