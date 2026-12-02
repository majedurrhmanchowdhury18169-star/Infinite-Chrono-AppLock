package com.infinitestudio.chronoapplock.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.databinding.ActivityAppListBinding
import com.infinitestudio.chronoapplock.databinding.ItemAppBinding
import com.infinitestudio.chronoapplock.util.PermissionHelper
import java.util.concurrent.Executors

/**
 * Displays installed launchable apps with real icons, search, All/Locked/Unlocked tabs,
 * and per-app lock toggles.
 */
class AppListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppListBinding
    private lateinit var prefs: PrefsManager
    private val executor = Executors.newSingleThreadExecutor()

    private val allApps = mutableListOf<AppItem>()
    private val filteredApps = mutableListOf<AppItem>()
    private lateinit var adapter: AppListAdapter

    private var currentQuery: String = ""
    private var currentTab: Int = TAB_ALL

    data class AppItem(
        val appName: String,
        val packageName: String,
        val icon: Drawable,
        var isLocked: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        currentQuery = intent.getStringExtra(EXTRA_SEARCH_QUERY).orEmpty()

        binding.btnBack.setOnClickListener { finish() }

        adapter = AppListAdapter(filteredApps) { item, locked ->
            item.isLocked = locked
            prefs.setAppLocked(item.packageName, locked)
            updateLockedBadge()
            if (currentTab != TAB_ALL) {
                applyFilters()
            }
        }

        binding.rvApps.layoutManager = LinearLayoutManager(this)
        binding.rvApps.adapter = adapter

        if (currentQuery.isNotBlank()) {
            binding.etSearch.setText(currentQuery)
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.tabFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                currentTab = tab?.position ?: TAB_ALL
                applyFilters()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) = Unit
            override fun onTabReselected(tab: TabLayout.Tab?) = Unit
        })

        updateLockedBadge()
        loadInstalledApps()
        maybePromptUsageAccess()
    }

    private fun maybePromptUsageAccess() {
        if (!PermissionHelper.hasUsageStatsPermission(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.usage_prompt_title)
                .setMessage(R.string.usage_prompt_message)
                .setPositiveButton("Open settings") { _, _ ->
                    PermissionHelper.openUsageAccessSettings(this)
                }
                .setNegativeButton("Not now", null)
                .show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun loadInstalledApps() {
        binding.progressLoading.visibility = View.VISIBLE
        binding.tvEmptyApps.visibility = View.GONE

        executor.execute {
            val pm = packageManager
            val lockedSet = prefs.getLockedPackages()
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL)

            val seenPackages = HashSet<String>()
            val loaded = mutableListOf<AppItem>()

            for (ri in resolved) {
                val appInfo = ri.activityInfo?.applicationInfo ?: continue
                val pkg = appInfo.packageName ?: continue
                if (pkg == packageName || !seenPackages.add(pkg)) continue

                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(pkg)
                val icon = runCatching { pm.getApplicationIcon(appInfo) }
                    .getOrElse { pm.defaultActivityIcon }

                loaded.add(
                    AppItem(
                        appName = label,
                        packageName = pkg,
                        icon = icon,
                        isLocked = lockedSet.contains(pkg)
                    )
                )
            }

            loaded.sortWith(compareByDescending<AppItem> { it.isLocked }.thenBy { it.appName.lowercase() })

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps.clear()
                allApps.addAll(loaded)
                binding.progressLoading.visibility = View.GONE
                applyFilters()
            }
        }
    }

    private fun applyFilters() {
        val q = currentQuery.trim().lowercase()
        val matching = allApps.filter { item ->
            val tabMatches = when (currentTab) {
                TAB_LOCKED -> item.isLocked
                TAB_UNLOCKED -> !item.isLocked
                else -> true
            }
            val queryMatches = q.isEmpty() ||
                item.appName.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q)
            tabMatches && queryMatches
        }

        filteredApps.clear()
        filteredApps.addAll(matching)
        adapter.notifyDataSetChanged()

        binding.tvEmptyApps.visibility = if (filteredApps.isEmpty() &&
            binding.progressLoading.visibility != View.VISIBLE
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun updateLockedBadge() {
        binding.tvLockedBadge.text = "${prefs.getLockedCount()} locked"
    }

    private class AppListAdapter(
        private val items: List<AppItem>,
        private val onToggle: (AppItem, Boolean) -> Unit
    ) : RecyclerView.Adapter<AppListAdapter.AppViewHolder>() {

        inner class AppViewHolder(val binding: ItemAppBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
            val binding = ItemAppBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return AppViewHolder(binding)
        }

        override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
            val item = items[position]
            holder.binding.ivAppIcon.setImageDrawable(item.icon)
            holder.binding.tvAppName.text = item.appName
            holder.binding.tvPackageName.text = item.packageName

            holder.binding.switchAppLock.setOnCheckedChangeListener(null)
            holder.binding.switchAppLock.isChecked = item.isLocked
            holder.binding.switchAppLock.setOnCheckedChangeListener { _, isChecked ->
                onToggle(item, isChecked)
            }
            holder.binding.root.setOnClickListener {
                holder.binding.switchAppLock.toggle()
            }
        }

        override fun getItemCount(): Int = items.size
    }

    companion object {
        const val EXTRA_SEARCH_QUERY = "extra_search_query"
        private const val TAB_ALL = 0
        private const val TAB_LOCKED = 1
        private const val TAB_UNLOCKED = 2
    }
}
