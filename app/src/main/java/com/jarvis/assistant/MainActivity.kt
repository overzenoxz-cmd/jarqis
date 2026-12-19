package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusTitle: TextView
    private lateinit var statusHint: TextView
    private lateinit var statusDot: View
    private lateinit var orb: ImageView
    private lateinit var toggleButton: Button
    private lateinit var appList: ListView
    private lateinit var appCount: TextView
    private var apps: MutableList<AppEntry> = mutableListOf()

    private val lockLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) finish()
        }

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted[Manifest.permission.RECORD_AUDIO] == true) startJarvis()
            else toast(getString(R.string.perm_needed))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusTitle = findViewById(R.id.statusTitle)
        statusHint = findViewById(R.id.statusHint)
        statusDot = findViewById(R.id.statusDot)
        orb = findViewById(R.id.orb)
        toggleButton = findViewById(R.id.toggleButton)
        appList = findViewById(R.id.appList)
        appCount = findViewById(R.id.appCount)
        appList.emptyView = findViewById(R.id.emptyText)

        toggleButton.setOnClickListener {
            if (JarvisService.running) {
                stopService(Intent(this, JarvisService::class.java))
                toggleButton.postDelayed({ refresh() }, 300)
            } else {
                ensurePermissionsThenStart()
            }
        }
        findViewById<Button>(R.id.addAppButton).setOnClickListener { showAppPicker() }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        appList.setOnItemClickListener { _, _, pos, _ ->
            val e = apps[pos]
            val lockLabel = if (e.locked) getString(R.string.unprotect) else getString(R.string.protect)
            AlertDialog.Builder(this)
                .setTitle(e.label)
                .setItems(arrayOf(getString(R.string.rename), lockLabel, getString(R.string.delete))) { _, which ->
                    when (which) {
                        0 -> {
                            askName(e.label) { name ->
                                apps[pos] = e.copy(label = name)
                                Prefs.saveApps(this, apps)
                                refresh()
                            }
                            return@setItems
                        }
                        1 -> {
                            if (!e.locked && !SecurityManager.hasPassword(this)) {
                                toast(getString(R.string.set_password_first))
                                return@setItems
                            }
                            apps[pos] = e.copy(locked = !e.locked)
                        }
                        else -> apps.removeAt(pos)
                    }
                    Prefs.saveApps(this, apps)
                    refresh()
                }
                .show()
        }
    }

    /** Dialog nama panggilan. Boleh beberapa nama dipisah koma, misalnya "wa, whatsapp". */
    private fun askName(initial: String, onSave: (String) -> Unit) {
        val view = layoutInflater.inflate(R.layout.dialog_rename, null)
        val input = view.findViewById<EditText>(R.id.renameInput)
        input.setText(initial)
        input.setSelection(input.text.length)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.name_dialog_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    .joinToString(", ")
                if (name.isEmpty()) {
                    input.error = getString(R.string.name_empty)
                } else {
                    dialog.dismiss()
                    onSave(name)
                }
            }
        }
        dialog.show()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.lockUiEnabled(this) && SecurityManager.hasPassword(this) && !Session.isUnlocked()) {
            lockLauncher.launch(Intent(this, LockActivity::class.java))
        }
        refresh()
    }

    private fun refresh() {
        apps = Prefs.apps(this)
        appList.adapter = AppAdapter(apps)
        appCount.text = apps.size.toString()

        val on = JarvisService.running
        statusTitle.text = getString(if (on) R.string.status_on else R.string.status_off)
        statusHint.text = when {
            on -> getString(R.string.status_on_hint)
            else -> getString(R.string.status_off_hint)
        }
        statusDot.setBackgroundResource(if (on) R.drawable.dot_on else R.drawable.dot_off)
        orb.setBackgroundResource(if (on) R.drawable.bg_orb_on else R.drawable.bg_orb_off)
        orb.setColorFilter(
            ContextCompat.getColor(this, if (on) R.color.jarvis_primary else R.color.jarvis_text_muted)
        )

        toggleButton.text = getString(if (on) R.string.stop_jarvis else R.string.start_jarvis)
        toggleButton.setBackgroundResource(if (on) R.drawable.bg_button_danger else R.drawable.bg_button_primary)
        toggleButton.setTextColor(
            ContextCompat.getColor(this, if (on) R.color.jarvis_danger else R.color.jarvis_on_primary)
        )
    }

    private fun ensurePermissionsThenStart() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) startJarvis() else permLauncher.launch(needed.toTypedArray())
    }

    private fun startJarvis() {
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.overlay_needed))
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        ContextCompat.startForegroundService(this, Intent(this, JarvisService::class.java))
        toggleButton.postDelayed({ refresh() }, 500)
    }

    private fun showAppPicker() {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = pm.queryIntentActivities(launcher, 0)
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, false) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        val names = installed.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.pick_app)
            .setItems(names) { _, i ->
                val e = installed[i]
                if (apps.any { it.pkg == e.pkg }) {
                    toast(getString(R.string.name_exists, e.label))
                } else {
                    askName(e.label) { name ->
                        apps.add(AppEntry(name, e.pkg, false))
                        Prefs.saveApps(this, apps)
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** Baris daftar: nama app, nama paket, dan ikon gembok jika dikunci. */
    private inner class AppAdapter(items: List<AppEntry>) :
        ArrayAdapter<AppEntry>(this@MainActivity, R.layout.item_app, items) {

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.item_app, parent, false)
            val e = getItem(position)!!
            v.findViewById<TextView>(R.id.itemLabel).text = e.label
            v.findViewById<TextView>(R.id.itemPkg).text = e.pkg
            v.findViewById<ImageView>(R.id.itemLock).visibility = if (e.locked) View.VISIBLE else View.GONE
            return v
        }
    }
}
