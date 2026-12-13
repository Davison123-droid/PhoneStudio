package dev.phonestudio

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.Toast

class AppsActivity : Activity() {

    private data class Entry(val label: String, val pkg: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pm = packageManager
        val entries = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { Entry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }

        val chosen = LinkedHashSet(Prefs.pinned(this))
        val list = ListView(this)
        list.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_multiple_choice, entries.map { it.label })
        entries.forEachIndexed { i, e -> list.setItemChecked(i, e.pkg in chosen) }

        list.setOnItemClickListener { _, _, i, _ ->
            val pkg = entries[i].pkg
            if (list.isItemChecked(i)) {
                if (chosen.size >= 8) {
                    list.setItemChecked(i, false)
                    Toast.makeText(this, "The taskbar holds up to 8 apps.", Toast.LENGTH_SHORT).show()
                    return@setOnItemClickListener
                }
                chosen.add(pkg)
            } else {
                chosen.remove(pkg)
            }
            Prefs.of(this).edit().putString(Prefs.APPS, chosen.joinToString(",")).apply()
        }
        setContentView(list)
    }
}
