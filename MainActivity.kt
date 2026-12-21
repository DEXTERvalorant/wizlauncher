package com.wiz.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AbsListView
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

class AppEntry(
    val pkg: String,
    val cls: String,
    val label: String,
    val icon: Drawable,
    val banner: Drawable?
)

class MenuItem(val title: String, val action: () -> Unit)

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("launcher", Context.MODE_PRIVATE) }
    private var all: List<AppEntry> = emptyList()
    private var shown: List<AppEntry> = emptyList()
    private lateinit var root: FrameLayout
    private lateinit var grid: GridView
    private val tiles = TileAdapter()
    private var longHandled = false

    // Remote keys that can be assigned to an app.
    private val shortcutKeys: Map<Int, String> = linkedMapOf<Int, String>().apply {
        put(KeyEvent.KEYCODE_PROG_RED, "Red")
        put(KeyEvent.KEYCODE_PROG_GREEN, "Green")
        put(KeyEvent.KEYCODE_PROG_YELLOW, "Yellow")
        put(KeyEvent.KEYCODE_PROG_BLUE, "Blue")
        for (i in 0..9) put(KeyEvent.KEYCODE_0 + i, i.toString())
    }

    private val wallpapers: List<Pair<String, IntArray>> = listOf(
        "Midnight" to intArrayOf(Color.parseColor("#0B1220"), Color.parseColor("#1B2A4A")),
        "Aurora" to intArrayOf(Color.parseColor("#04151A"), Color.parseColor("#0F4C4A")),
        "Violet" to intArrayOf(Color.parseColor("#150B2B"), Color.parseColor("#4A1F6B")),
        "Ember" to intArrayOf(Color.parseColor("#1A0B0B"), Color.parseColor("#6B2A1F")),
        "Black" to intArrayOf(Color.BLACK, Color.parseColor("#0A0A0A"))
    )

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun dialog(): AlertDialog.Builder =
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

    // ---------- preferences helpers ----------

    private fun getList(key: String): MutableList<String> =
        (prefs.getString(key, "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()

    private fun putList(key: String, list: List<String>) {
        prefs.edit().putString(key, list.joinToString(",")).apply()
    }

    private fun shortcutNameFor(pkg: String): String? =
        shortcutKeys.entries.firstOrNull { prefs.getString("sc_" + it.key, null) == pkg }?.value

    private fun clearShortcutFor(pkg: String) {
        val edit = prefs.edit()
        for (code in shortcutKeys.keys) {
            if (prefs.getString("sc_$code", null) == pkg) edit.remove("sc_$code")
        }
        edit.apply()
    }

    private fun labelOf(pkg: String): String = all.firstOrNull { it.pkg == pkg }?.label ?: pkg

    // ---------- lifecycle ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(56), dp(32), dp(56), dp(20))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "WIZ Launcher"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clock = TextClock(this).apply {
            format12Hour = "h:mm a  ·  EEE, d MMM"
            format24Hour = "HH:mm  ·  EEE, d MMM"
            textSize = 22f
            setTextColor(Color.parseColor("#E5E7EB"))
        }
        top.addView(
            clock,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        column.addView(
            top,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(210)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(18)
            verticalSpacing = dp(18)
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            selector = makeSelector()
            setDrawSelectorOnTop(true)
            isFocusable = true
            isFocusableInTouchMode = true
            isVerticalScrollBarEnabled = false
            setAdapter(tiles)
            onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
                shown.getOrNull(pos)?.let { launch(it.pkg) }
            }
            onItemLongClickListener = AdapterView.OnItemLongClickListener { _, _, pos, _ ->
                showAppMenu(pos)
                true
            }
        }
        val gridParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        gridParams.topMargin = dp(24)
        column.addView(grid, gridParams)

        val hint = TextView(this).apply {
            text = "Hold OK: app options   •   Menu: launcher settings   •   Colour / number keys: app shortcuts"
            textSize = 14f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
        }
        column.addView(
            hint,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)
        applyWallpaper()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
    }

    override fun onStop() {
        try {
            unregisterReceiver(packageReceiver)
        } catch (e: IllegalArgumentException) {
            // not registered
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        grid.requestFocus()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Pressing Home while already on the launcher jumps back to the first tile.
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME) && shown.isNotEmpty()) {
            grid.setSelection(0)
        }
    }

    // Home screen: the Back button does nothing.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
    }

    // ---------- keys ----------

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (e.action == KeyEvent.ACTION_DOWN) {
                if (e.repeatCount == 0) {
                    longHandled = false
                } else {
                    if (!longHandled) {
                        longHandled = true
                        showAppMenu(grid.selectedItemPosition)
                    }
                    return true
                }
            } else if (e.action == KeyEvent.ACTION_UP && longHandled) {
                longHandled = false
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.repeatCount == 0) showMainMenu()
            return true
        }
        if (shortcutKeys.containsKey(keyCode) && event.repeatCount == 0) {
            val pkg = prefs.getString("sc_$keyCode", null)
            if (pkg != null) {
                launch(pkg)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ---------- apps ----------

    private fun loadApps(): List<AppEntry> {
        val pm = packageManager
        val found = LinkedHashMap<String, AppEntry>()
        // TV apps first, then ordinary launcher apps. One tile per package.
        for (category in arrayOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(query, 0)) {
                val ai = info.activityInfo ?: continue
                if (ai.packageName == packageName) continue
                if (found.containsKey(ai.packageName)) continue
                val banner: Drawable? = try {
                    pm.getActivityBanner(ComponentName(ai.packageName, ai.name))
                } catch (e: Exception) {
                    null
                }
                found[ai.packageName] = AppEntry(
                    ai.packageName,
                    ai.name,
                    info.loadLabel(pm).toString(),
                    info.loadIcon(pm),
                    banner
                )
            }
        }
        return found.values.toList()
    }

    private fun refresh() {
        all = loadApps()
        val hidden = getList("hidden")
        val order = getList("order")
        val byPkg = all.associateBy { it.pkg }
        val ordered = ArrayList<AppEntry>()
        for (p in order) {
            val entry = byPkg[p]
            if (entry != null) ordered.add(entry)
        }
        ordered.addAll(all.filter { !order.contains(it.pkg) }.sortedBy { it.label.lowercase() })
        shown = ordered.filter { !hidden.contains(it.pkg) }
        tiles.notifyDataSetChanged()
    }

    private fun saveOrder(visible: List<String>) {
        val hidden = getList("hidden")
        val hiddenKnown = all.map { it.pkg }.filter { hidden.contains(it) && !visible.contains(it) }
        putList("order", visible + hiddenKnown)
    }

    private fun moveTo(pkg: String, index: Int) {
        val ids = shown.map { it.pkg }.toMutableList()
        val from = ids.indexOf(pkg)
        if (from < 0) return
        ids.removeAt(from)
        val to = index.coerceIn(0, ids.size)
        ids.add(to, pkg)
        saveOrder(ids)
        refresh()
        grid.setSelection(to)
    }

    private fun hide(pkg: String) {
        val hidden = getList("hidden")
        if (!hidden.contains(pkg)) hidden.add(pkg)
        putList("hidden", hidden)
        refresh()
        toast("Hidden. Menu → Hidden apps to bring it back.")
    }

    private fun launch(pkg: String) {
        val app = all.firstOrNull { it.pkg == pkg }
        if (app == null) {
            toast("App not found")
            return
        }
        try {
            val intent = Intent(Intent.ACTION_MAIN)
                .setComponent(ComponentName(app.pkg, app.cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
        } catch (e: Exception) {
            toast("Cannot open " + app.label)
        }
    }

    private fun appInfo(pkg: String) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            toast("App info is not available on this box")
        }
    }

    // ---------- menus ----------

    private fun showItems(title: String, items: List<MenuItem>) {
        dialog()
            .setTitle(title)
            .setItems(items.map { it.title }.toTypedArray()) { _, which -> items[which].action() }
            .show()
    }

    private fun showAppMenu(pos: Int) {
        val app = shown.getOrNull(pos) ?: return
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("Open") { launch(app.pkg) })
        if (pos > 0) {
            items.add(MenuItem("Move to first") { moveTo(app.pkg, 0) })
            items.add(MenuItem("Move earlier") { moveTo(app.pkg, pos - 1) })
        }
        if (pos < shown.size - 1) {
            items.add(MenuItem("Move later") { moveTo(app.pkg, pos + 1) })
            items.add(MenuItem("Move to last") { moveTo(app.pkg, shown.size - 1) })
        }
        items.add(MenuItem("Hide from home") { hide(app.pkg) })
        items.add(MenuItem("Assign remote key…") { pickKey(app) })
        if (shortcutNameFor(app.pkg) != null) {
            items.add(MenuItem("Remove remote key") {
                clearShortcutFor(app.pkg)
                tiles.notifyDataSetChanged()
            })
        }
        items.add(MenuItem("App info") { appInfo(app.pkg) })
        showItems(app.label, items)
    }

    private fun pickKey(app: AppEntry) {
        val codes = shortcutKeys.keys.toList()
        val names = codes.map { code ->
            val current = prefs.getString("sc_$code", null)
            shortcutKeys.getValue(code) + (if (current != null) "   (" + labelOf(current) + ")" else "")
        }
        dialog()
            .setTitle("Remote key for " + app.label)
            .setItems(names.toTypedArray()) { _, which ->
                clearShortcutFor(app.pkg)
                prefs.edit().putString("sc_" + codes[which], app.pkg).apply()
                tiles.notifyDataSetChanged()
                toast(shortcutKeys.getValue(codes[which]) + " now opens " + app.label)
            }
            .show()
    }

    private fun showMainMenu() {
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("Hidden apps…") { showHidden() })
        items.add(MenuItem("Wallpaper…") { pickWallpaper() })
        items.add(MenuItem("Reset app order") {
            putList("order", emptyList())
            refresh()
        })
        items.add(MenuItem("Clear all remote keys") {
            val edit = prefs.edit()
            for (code in shortcutKeys.keys) edit.remove("sc_$code")
            edit.apply()
            tiles.notifyDataSetChanged()
        })
        items.add(MenuItem("System settings") {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                toast("Settings are not available")
            }
        })
        showItems("Launcher menu", items)
    }

    private fun showHidden() {
        val pkgs = getList("hidden").filter { p -> all.any { it.pkg == p } }
        if (pkgs.isEmpty()) {
            toast("No hidden apps")
            return
        }
        val checked = BooleanArray(pkgs.size) { true }
        dialog()
            .setTitle("Hidden apps (untick to show again)")
            .setMultiChoiceItems(pkgs.map { labelOf(it) }.toTypedArray(), checked) { _, i, value ->
                checked[i] = value
            }
            .setPositiveButton("Apply") { _, _ ->
                putList("hidden", pkgs.filterIndexed { i, _ -> checked[i] })
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickWallpaper() {
        val current = prefs.getInt("wallpaper", 0).coerceIn(0, wallpapers.size - 1)
        dialog()
            .setTitle("Wallpaper")
            .setSingleChoiceItems(wallpapers.map { it.first }.toTypedArray(), current) { d, which ->
                prefs.edit().putInt("wallpaper", which).apply()
                applyWallpaper()
                d.dismiss()
            }
            .show()
    }

    private fun applyWallpaper() {
        val index = prefs.getInt("wallpaper", 0).coerceIn(0, wallpapers.size - 1)
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, wallpapers[index].second)
    }

    // ---------- tiles ----------

    private fun makeSelector(): Drawable = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(Color.argb(40, 255, 255, 255))
        setStroke(dp(3), Color.WHITE)
    }

    private inner class TileView(context: Context) : FrameLayout(context) {
        private val image = ImageView(context)
        private val label = TextView(context)
        private val badge = TextView(context)

        init {
            layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(118))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#1F2937"))
            }
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND

            addView(
                image,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            label.apply {
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(8), dp(4), dp(8), dp(8))
            }
            addView(
                label,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )

            badge.apply {
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.parseColor("#CC2563EB"))
                }
            }
            val badgeParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
            badgeParams.setMargins(dp(6), dp(6), dp(6), dp(6))
            addView(badge, badgeParams)
        }

        fun bind(app: AppEntry) {
            val banner = app.banner
            if (banner != null) {
                image.scaleType = ImageView.ScaleType.CENTER_CROP
                image.setPadding(0, 0, 0, 0)
                image.setImageDrawable(banner)
                label.visibility = View.GONE
            } else {
                image.scaleType = ImageView.ScaleType.FIT_CENTER
                image.setPadding(dp(40), dp(14), dp(40), dp(34))
                image.setImageDrawable(app.icon)
                label.text = app.label
                label.visibility = View.VISIBLE
            }
            val key = shortcutNameFor(app.pkg)
            if (key != null) {
                badge.text = key
                badge.visibility = View.VISIBLE
            } else {
                badge.visibility = View.GONE
            }
        }
    }

    private inner class TileAdapter : BaseAdapter() {
        override fun getCount(): Int = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = (convertView as? TileView) ?: TileView(this@MainActivity)
            view.bind(shown[position])
            return view
        }
    }
}
