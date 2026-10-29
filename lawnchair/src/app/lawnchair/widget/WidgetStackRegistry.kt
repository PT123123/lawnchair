package app.lawnchair.widget

import android.content.Context
import android.util.Log
import android.view.View
import app.lawnchair.LawnchairAppWidgetHostView
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import java.io.File
import java.lang.ref.WeakReference
import org.json.JSONArray
import org.json.JSONObject

/** Groups equal-sized home-screen widgets. The grouping key is the stable workspace row id. */
object WidgetStackRegistry {
    private const val TAG = "WidgetStacks"
    private val lock = Any()
    private val views = mutableMapOf<Long, WeakReference<LawnchairAppWidgetHostView>>()

    @JvmStatic
    fun addToStack(context: Context, targetItemId: Long, draggedItemId: Long) {
        if (targetItemId == draggedItemId) return
        synchronized(lock) {
            val state = read(context)
            val groups = state.groups
            val targetGroup = groups.firstOrNull { targetItemId in it } ?: mutableListOf(targetItemId)
            val draggedGroup = groups.firstOrNull { draggedItemId in it }
            if (targetGroup !in groups) groups += targetGroup
            if (draggedGroup != null && draggedGroup !== targetGroup) {
                targetGroup += draggedGroup.filterNot { it in targetGroup }
                groups.remove(draggedGroup)
            } else if (draggedItemId !in targetGroup) {
                targetGroup += draggedItemId
            }
            targetGroup.distinct().also {
                targetGroup.clear()
                targetGroup.addAll(it)
            }
            if (targetGroup.size < 2) groups.remove(targetGroup)
            write(context, state)
            applyAll(context, state)
        }
    }

    @JvmStatic
    fun registerView(view: LawnchairAppWidgetHostView) {
        val itemId = (view.tag as? LauncherAppWidgetInfo)?.id?.toLong() ?: return
        synchronized(lock) { views[itemId] = WeakReference(view) }
        view.post { synchronized(lock) { applyAll(view.context, read(view.context)) } }
    }

    @JvmStatic
    fun unregisterView(view: LawnchairAppWidgetHostView) {
        val itemId = (view.tag as? LauncherAppWidgetInfo)?.id?.toLong() ?: return
        synchronized(lock) {
            if (views[itemId]?.get() === view) views.remove(itemId)
            val state = read(view.context)
            state.groups.firstOrNull { itemId in it && it.size > 1 }?.let { group ->
                val active = state.active[groupKey(group)]?.takeIf { it in group } ?: group.first()
                applyGroup(group, active)
            }
        }
    }

    @JvmStatic
    fun isStackMember(itemId: Long, context: Context): Boolean =
        synchronized(lock) { read(context).groups.any { itemId in it && it.size > 1 } }

    @JvmStatic
    fun removeItem(context: Context, itemId: Long) {
        synchronized(lock) {
            val state = read(context)
            val group = state.groups.firstOrNull { itemId in it } ?: return
            group.remove(itemId)
            state.active.remove(groupKey(group + itemId))
            if (group.size < 2) {
                state.groups.remove(group)
                group.forEach {
                    views[it]?.get()?.apply {
                        setStackIndicator(0, 0)
                        visibility = View.VISIBLE
                    }
                }
                state.active.remove(groupKey(group))
            } else {
                val active = state.active[groupKey(group)]?.takeIf { it in group } ?: group.first()
                state.active[groupKey(group)] = active
                applyGroup(group, active)
            }
            write(context, state)
            views.remove(itemId)
        }
    }

    @JvmStatic
    fun onSwipe(view: LawnchairAppWidgetHostView, forward: Boolean) {
        val itemId = (view.tag as? LauncherAppWidgetInfo)?.id?.toLong() ?: return
        synchronized(lock) {
            val state = read(view.context)
            val group = state.groups.firstOrNull { itemId in it && it.size > 1 } ?: return
            val current = group.indexOf(itemId).coerceAtLeast(0)
            val next = Math.floorMod(current + if (forward) 1 else -1, group.size)
            state.active[groupKey(group)] = group[next]
            write(view.context, state)
            applyGroup(group, group[next])
        }
    }

    private fun applyAll(context: Context, state: StackState) {
        state.groups.forEach { group ->
            if (group.size > 1) {
                val active = state.active[groupKey(group)]?.takeIf { it in group } ?: group.first()
                applyGroup(group, active)
            }
        }
        views.entries.removeAll { it.value.get() == null }
    }

    private fun applyGroup(group: List<Long>, activeItemId: Long) {
        val visibleItemId = if (views[activeItemId]?.get() != null) {
            activeItemId
        } else {
            group.firstOrNull { views[it]?.get() != null } ?: activeItemId
        }
        group.forEachIndexed { index, itemId ->
            val view = views[itemId]?.get() ?: return@forEachIndexed
            view.setStackIndicator(index + 1, group.size)
            view.visibility = if (itemId == visibleItemId) View.VISIBLE else View.GONE
        }
        views[visibleItemId]?.get()?.bringToFront()
    }

    private data class StackState(
        val groups: MutableList<MutableList<Long>> = mutableListOf(),
        val active: MutableMap<String, Long> = mutableMapOf(),
    )

    private fun read(context: Context): StackState = runCatching {
        val file = stateFile(context)
        if (!file.exists()) return StackState()
        val json = JSONObject(file.readText())
        val groupsJson = json.optJSONArray("groups") ?: JSONArray()
        val groups = mutableListOf<MutableList<Long>>()
        for (i in 0 until groupsJson.length()) {
            val groupJson = groupsJson.optJSONArray(i) ?: continue
            val group = mutableListOf<Long>()
            for (j in 0 until groupJson.length()) {
                val id = groupJson.optLong(j, -1)
                if (id >= 0) group += id
            }
            if (group.size > 1) groups += group
        }
        val active = mutableMapOf<String, Long>()
        val activeJson = json.optJSONObject("active") ?: JSONObject()
        activeJson.keys().forEach { key -> active[key] = activeJson.optLong(key) }
        StackState(groups, active)
    }.onFailure { Log.e(TAG, "Could not read widget stacks", it) }.getOrDefault(StackState())

    private fun write(context: Context, state: StackState) {
        val json = JSONObject()
        val groupsJson = JSONArray()
        state.groups.filter { it.size > 1 }.forEach { group ->
            val groupJson = JSONArray()
            group.forEach(groupJson::put)
            groupsJson.put(groupJson)
        }
        val activeJson = JSONObject()
        state.active.forEach { (key, value) -> activeJson.put(key, value) }
        json.put("groups", groupsJson)
        json.put("active", activeJson)
        val file = stateFile(context)
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.toString())
        if (!temp.renameTo(file)) {
            file.writeText(json.toString())
            temp.delete()
        }
    }

    private fun stateFile(context: Context) = File(context.filesDir, "widget_stacks.json")

    private fun groupKey(group: List<Long>) = group.sorted().joinToString(",")
}
