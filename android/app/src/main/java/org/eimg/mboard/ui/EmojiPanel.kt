package org.eimg.mboard.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.eimg.mboard.R
import org.eimg.mboard.engine.*
import java.util.concurrent.Executors

/** Parsing, glyph checks and ranking stay on a serial worker. */
private object EmojiData {
    val queue = Executors.newSingleThreadExecutor()
    private var cached: EmojiCatalog? = null
    fun load(context: Context): EmojiCatalog {
        cached?.let { return it }
        val paint = Paint().apply { textSize = 32f }
        val common = context.assets.open("language/Everyday.txt").bufferedReader().use { it.readLines() }
        return context.assets.open("language/Emoji.tsv").bufferedReader().useLines { rows ->
            EmojiCatalog(rows, common) { paint.hasGlyph(it) }.also { cached = it }
        }
    }
}

internal fun searchNumbers(context: Context, prefs: Prefs, height: Int) =
    prefs.numbers && height >= context.dp(Dimensions.SEARCH_RESULTS + 46 + 4 + 6 * 27)

@SuppressLint("ViewConstructor")
internal class EmojiPanel(
    context: Context, private val prefs: Prefs, private var my: Boolean, private val baseHeight: Int,
    private val select: (String) -> Boolean, private val close: () -> Unit, private val tick: (Boolean) -> Unit,
    private val deleteFromEditor: () -> Unit
) : LinearLayout(context), TouchTarget {
    private var catalog: EmojiCatalog? = null
    private val query = EmojiQuery()
    private val resultsHeight = context.dp(Dimensions.SEARCH_RESULTS)
    private val searchHeight = with(resources.configuration) {
        if (Dimensions.tablet(screenWidthDp, screenHeightDp)) baseHeight + resultsHeight else baseHeight
    }
    private var category = ""
    private var shift = Shift.OFF
    private var layer = Layer.LETTERS
    private var variants: List<Emoji> = emptyList()
    private var disposed = false
    private var searching = false
    private var keys: Keys? = null
    private var strip: LinearLayout? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var generation = 0L
    private var deleteKey: KeyCap? = null
    private var recentRow: LinearLayout? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(context.colors.base)
        loading("Opening emoji…")
        val version = generation
        val app = context.applicationContext
        EmojiData.queue.execute {
            val data = runCatching { EmojiData.load(app) }.getOrNull()
            main.post {
                if (generation == version) {
                    catalog = data
                    if (data == null || data.categories.isEmpty()) loading("No supported emoji found")
                    else {
                        category = data.categories.keys.first()
                        browse()
                    }
                }
            }
        }
    }

    private fun loading(text: String) {
        removeAllViews()
        item(context.label(text).apply { gravity = Gravity.CENTER }, 16)
        item(context.action("Back to keyboard") { close() })
    }

    fun dispose() {
        disposed = true
        generation++
        keys?.retire()
        deleteKey?.retire()
        query.clear()
    }

    private fun insert(emoji: Emoji, fromRecent: Boolean = false) {
        if (!disposed && select(emoji.glyph)) {
            if (prefs.flag("rememberEmoji", true)) {
                val old = prefs.data.getString("recents", "").orEmpty().split(' ')
                val items = (listOf(emoji.glyph) + old).filter { it.isNotEmpty() }.distinct().take(8)
                prefs.data.edit().putString("recents", items.joinToString(" ")).apply()
                if (!fromRecent) updateRecents()
            }
            tick(false)
            if (variants.isNotEmpty()) back()
            else if (searching) close()
        }
    }

    private fun back() {
        if (variants.isNotEmpty()) {
            variants = emptyList()
            if (searching) search() else browse()
        } else if (searching) {
            searching = false
            query.clear()
            browse()
        } else close()
    }

    private fun variantsOf(item: Emoji): Boolean {
        val options = catalog?.variants(item).orEmpty()
        if (options.isEmpty()) return false
        variants = options
        browse()
        return true
    }

    private fun resize(height: Int) {
        val params = layoutParams ?: return
        if (params.height > 0 && params.height != height) {
            params.height = height
            layoutParams = params
        }
    }

    private fun browse() {
        resize(baseHeight)
        val data = catalog ?: return
        generation++
        val variantsOpen = variants.isNotEmpty()
        keys?.retire()
        deleteKey?.retire()
        deleteKey = null
        recentRow = null
        keys = null
        strip = null
        removeAllViews()
        val heading = if (variantsOpen) "Choose a variant" else "Emoji"
        item(context.row().apply {
            addView(context.iconButton(R.drawable.ic_back, "Back") { back() }, context.dp(48), -1)
            weighted(context.label(heading, 17f, context.colors.ink, true))
            if (!variantsOpen) addView(context.iconButton(R.drawable.ic_search, "Search emoji") {
                searching = true
                search()
            }, context.dp(48), -1)
            if (!variantsOpen) {
                val erase = KeyCap(context, Key("⌫", command = Command.DELETE, name = "Delete"),
                    this@EmojiPanel, prefs, false, context.colors, 18, KeyPopup(context), BurmeseMetrics(context, 18))
                deleteKey = erase
                addView(erase, context.dp(48), -1)
            }
        }, 0, height = context.dp(44))
        val items = if (variantsOpen) variants else data.categories[category].orEmpty()
        if (!variantsOpen && prefs.flag("rememberEmoji", true)) {
            recentRow = context.row().also { item(it, 0, height = context.dp(44)) }
            updateRecents()
        }
        val grid = GridView(context).apply {
            numColumns = (resources.displayMetrics.widthPixels / context.dp(46)).coerceIn(6, 12)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = object : BaseAdapter() {
                override fun getCount() = items.size
                override fun getItem(position: Int) = items[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(i: Int, recycled: View?, parent: ViewGroup): View =
                    (recycled as? TextView ?: context.label("", 25f)).apply {
                        text = items[i].glyph
                        contentDescription = items[i].name
                        gravity = Gravity.CENTER
                        layoutParams = AbsListView.LayoutParams(-1, context.dp(48))
                    }
            }
            setOnItemClickListener { _, _, pos, _ -> insert(items[pos]) }
            if (!variantsOpen) setOnItemLongClickListener { _, _, pos, _ -> variantsOf(items[pos]) }
        }
        addView(grid, LayoutParams(-1, 0, 1f))
        if (!variantsOpen) {
            val tabs = context.row()
            val bar = HorizontalScrollView(context).apply { addView(tabs) }
            data.categories.forEach { (name, list) ->
                val active = category == name
                val tab = context.label(list.first().glyph, 19f).apply {
                    gravity = Gravity.CENTER
                    contentDescription = name
                    isSelected = active
                    background = context.ripple(if (active) context.colors.soft else 0)
                    setOnClickListener { category = name; browse() }
                }
                tabs.addView(tab, context.dp(46), -1)
                if (active) bar.post { bar.scrollTo(tab.left - bar.width / 2, 0) }
            }
            item(bar, 0, height = context.dp(44))
        }
    }

    private fun updateRecents() {
        val row = recentRow ?: return
        val saved = catalog?.recent(prefs.data.getString("recents", "").orEmpty().split(' ')) ?: return
        row.removeAllViews()
        // Keep the glyph under the finger stable for repeat taps within this row.
        for (emoji in saved) row.weighted(cell(emoji, fromRecent = true), height = -1)
        repeat(8 - saved.size) { row.weighted(View(context), height = -1) }
        row.visibility = if (saved.isEmpty()) GONE else VISIBLE
    }

    private fun cell(emoji: Emoji, fromRecent: Boolean = false) = context.label(emoji.glyph, 23f).apply {
        gravity = Gravity.CENTER
        contentDescription = emoji.name
        background = context.ripple(0)
        setOnClickListener { insert(emoji, fromRecent) }
        setOnLongClickListener { variantsOf(emoji) }
    }

    private fun search() {
        deleteKey?.retire()
        deleteKey = null
        recentRow = null
        resize(searchHeight)
        removeAllViews()
        val results = context.row()
        strip = results
        item(HorizontalScrollView(context).apply { addView(results) }, 0, height = resultsHeight)
        keys = Keys(context, prefs, this).also { addView(it, LayoutParams(-1, 0, 1f)) }
        update()
    }

    private fun update() {
        val data = catalog ?: return
        val row = strip ?: return
        val current = query.text
        val token = ++generation
        val numbers = searchNumbers(context, prefs, searchHeight)
        keys?.render(Layout(my, layer, shift, FieldRules(), numbers, "Done"),
            heightLimit = searchHeight - resultsHeight)
        keys?.toolbar(listOf(
            Tool("", "Back to emoji", icon = R.drawable.ic_back) { back() },
            Tool(current.ifEmpty { "Search emoji" }, if (current.isEmpty()) "Clear emoji search" else "Clear emoji search, $current", 4f) { query.clear(); update() },
            Tool("", "Close emoji", icon = R.drawable.ic_close) { close() }
        ))
        row.removeAllViews()
        EmojiData.queue.execute {
            if (generation != token) return@execute
            val matches = if (current.isBlank()) data.categories.values.first().take(24)
                else data.search(current).take(64)
            main.post {
                if (generation == token) {
                    if (matches.isEmpty()) row.addView(context.label("   No matches", 15f))
                    for (emoji in matches) row.addView(cell(emoji), context.dp(48), -1)
                    (row.parent as? HorizontalScrollView)?.scrollTo(0, 0)
                }
            }
        }
    }

    override fun accept(key: Key, alternate: String?) {
        if (disposed || variants.isNotEmpty()) return
        if (!searching) {
            if (key.command == Command.DELETE) deleteFromEditor()
            return
        }
        if (alternate == null) tick(false)
        when (key.command) {
            Command.TYPE -> {
                query.input(alternate ?: key.label, prefs.correctAA)
                shift = Shift.OFF
            }
            Command.DELETE -> query.erase()
            Command.SPACE -> query.input(" ", false)
            Command.SHIFT -> shift = if (shift == Shift.OFF) Shift.ONCE else Shift.OFF
            Command.SYMBOLS -> layer = if (layer == Layer.LETTERS) Layer.SYMBOLS else Layer.LETTERS
            Command.MORE -> layer = if (layer == Layer.MORE) Layer.SYMBOLS else Layer.MORE
            Command.LANGUAGE -> return switchLanguage()
            Command.ENTER -> return close()
        }
        update()
    }
    override fun switchLanguage() {
        my = !my
        shift = Shift.OFF
        layer = Layer.LETTERS
        query.seal()
        update()
    }
    override fun feedback(alternate: Boolean) = tick(alternate)
    override fun openEmoji() { if (!disposed && searching) back() }
    override fun moveCursor(steps: Int) = Unit
}
