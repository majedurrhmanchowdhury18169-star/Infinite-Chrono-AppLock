package com.infinitestudio.chronoapplock.ui

import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.infinitestudio.chronoapplock.R
import com.infinitestudio.chronoapplock.data.PrefsManager
import com.infinitestudio.chronoapplock.databinding.ActivityIntruderLogBinding
import com.infinitestudio.chronoapplock.databinding.ItemIntruderBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays break-in alerts (timestamp, target package, and optional front-camera capture).
 */
class IntruderLogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIntruderLogBinding
    private lateinit var prefs: PrefsManager
    private val logs = mutableListOf<PrefsManager.IntruderEntry>()
    private lateinit var adapter: IntruderAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIntruderLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        binding.btnBack.setOnClickListener { finish() }

        adapter = IntruderAdapter(logs) { entry ->
            val path = entry.photoPath
            if (!path.isNullOrBlank() && File(path).exists()) {
                showFullPhotoDialog(entry, path)
            }
        }

        binding.rvIntruders.layoutManager = LinearLayoutManager(this)
        binding.rvIntruders.adapter = adapter

        binding.btnClearLogs.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Clear Break-in Logs?")
                .setMessage("This will delete all recorded break-in alerts and photos.")
                .setPositiveButton("Clear") { _, _ ->
                    File(filesDir, "intruders").deleteRecursively()
                    prefs.clearIntruderLogs()
                    loadLogs()
                    Toast.makeText(this, "Break-in logs cleared", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        loadLogs()
    }

    private fun loadLogs() {
        logs.clear()
        logs.addAll(prefs.getIntruderLogs())
        adapter.notifyDataSetChanged()
        binding.tvEmptyLogs.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showFullPhotoDialog(entry: PrefsManager.IntruderEntry, path: String) {
        val bitmap = BitmapFactory.decodeFile(path) ?: return
        val imageView = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            setPadding(24, 24, 24, 8)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Intruder Capture — ${entry.appName}")
            .setView(imageView)
            .setPositiveButton("Close", null)
            .show()
    }

    private class IntruderAdapter(
        private val items: List<PrefsManager.IntruderEntry>,
        private val onItemClick: (PrefsManager.IntruderEntry) -> Unit
    ) : RecyclerView.Adapter<IntruderAdapter.IntruderViewHolder>() {

        private val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        inner class IntruderViewHolder(val binding: ItemIntruderBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): IntruderViewHolder {
            val binding = ItemIntruderBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return IntruderViewHolder(binding)
        }

        override fun onBindViewHolder(holder: IntruderViewHolder, position: Int) {
            val item = items[position]
            holder.binding.tvTargetApp.text = item.appName.ifBlank { item.targetPackage }
            holder.binding.tvTargetPackage.text = item.targetPackage
            holder.binding.tvTimestamp.text = formatter.format(Date(item.timestamp))

            val photoFile = item.photoPath?.let { File(it) }
            if (photoFile != null && photoFile.exists()) {
                val bmp = BitmapFactory.decodeFile(photoFile.absolutePath)
                if (bmp != null) {
                    holder.binding.ivIntruderPhoto.setImageBitmap(bmp)
                } else {
                    holder.binding.ivIntruderPhoto.setImageResource(R.drawable.ic_intruder)
                }
            } else {
                holder.binding.ivIntruderPhoto.setImageResource(R.drawable.ic_intruder)
            }

            holder.binding.root.setOnClickListener { onItemClick(item) }
        }

        override fun getItemCount(): Int = items.size
    }
}
