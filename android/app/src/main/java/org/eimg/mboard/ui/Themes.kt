package org.eimg.mboard.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.*

class Themes : Activity() {
    private val prefs by lazy { Prefs(this) }
    private lateinit var preview: Sample
    private lateinit var choices: LinearLayout
    private lateinit var photoControls: LinearLayout
    private var photo: Bitmap? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page("Keyboard themes") {
            preview = Sample(context)
            item(preview, 14, height = dp(164))
            title("Palette")
            note("System follows light and dark mode. Your choice applies immediately.")
            choices = column()
            item(choices, 0)
            title("Photo • ဓာတ်ပုံ")
            note("Keep one cropped background on this device. Picking a new photo replaces the previous copy.")
            item(action("Choose photo", true) {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "image/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }, 42)
            })
            photoControls = column()
            item(photoControls)
        }
        update()
        load()
    }

    private fun load() = Photos.load(this) {
        if (!isDestroyed && !isFinishing) {
            photo = it
            update()
        }
    }

    private fun update() {
        preview.style = prefs.theme
        preview.photo = photo
        preview.focus = prefs.focus
        preview.contentDescription = "Keyboard preview, " + BoardStyle.names[prefs.theme]
        preview.invalidate()
        choices.removeAllViews()
        BoardStyle.names.forEachIndexed { i, name ->
            if (i == BoardStyle.PHOTO && photo == null) return@forEachIndexed
            val active = i == prefs.theme
            val palette = BoardStyle.palette(i, night)
            val tile = row().apply {
                background = ripple(if (active) colors.soft else colors.card)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                val dot = View(context).apply {
                    background = tile(palette.base, 20).apply { setStroke(dp(7), palette.accent) }
                }
                addView(dot, dp(34), dp(34))
                weighted(label(name, 17f, colors.ink, active), gap = 14)
                addView(label(if (active) "✓" else "", 21f, colors.accent, true))
                contentDescription = name
                isSelected = active
                setOnClickListener {
                    prefs.set("theme", i)
                    update()
                }
            }
            choices.item(tile)
        }
        photoControls.removeAllViews()
        if (photo != null) with(photoControls) {
            if (prefs.theme == BoardStyle.PHOTO) {
                note("Crop position")
                item(SeekBar(context).apply {
                    contentDescription = "Photo crop position"
                    max = 100
                    progress = prefs.focus
                    minimumHeight = dp(48)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(view: SeekBar, value: Int, user: Boolean) {
                            if (user) {
                                prefs.set("focus", value)
                                preview.focus = value
                                preview.invalidate()
                            }
                        }
                        override fun onStartTrackingTouch(view: SeekBar) = Unit
                        override fun onStopTrackingTouch(view: SeekBar) = Unit
                    })
                })
            }
            item(action("Remove photo") {
                AlertDialog.Builder(this@Themes).setTitle("Delete this background?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        Photos.remove(this@Themes) { success ->
                            if (success) {
                                if (prefs.theme == BoardStyle.PHOTO) prefs.set("theme", 0)
                                photo = null
                                update()
                            } else errorNotice()
                        }
                    }.show()
            })
        }
    }

    private fun errorNotice() = Toast.makeText(this, "Could not update photo", Toast.LENGTH_LONG).show()

    @Deprecated("Platform document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        Photos.import(this, uri) { success ->
            if (success) {
                prefs.set("theme", BoardStyle.PHOTO)
                prefs.set("focus", 50)
                load()
            } else errorNotice()
        }
    }
}

private class Sample(context: Context) : View(context) {
    var style = 0
    private var backdrop: PhotoBackground? = null
    var focus = 50
        set(value) {
            field = value
            backdrop = photo?.let { PhotoBackground(it, field) }
        }
    var photo: Bitmap? = null
        set(value) {
            field = value
            backdrop = value?.let { PhotoBackground(it, focus) }
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val letters = listOf("ဆ တ န မ အ ပ က င", "ေ ျ ိ ် ါ ့ ြ ု", "⇧ ဖ ထ ခ လ ဘ ည ⌫").map { it.split(' ') }
    override fun onDraw(canvas: Canvas) {
        val p = BoardStyle.palette(style, context.night)
        val unit = width / 8.4f
        val row = height / 3.45f
        path.reset()
        path.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 30f, 30f, Path.Direction.CW)
        canvas.clipPath(path)
        canvas.drawColor(p.base)
        if (style == BoardStyle.PHOTO) backdrop?.let {
            it.setBounds(0, 0, width, height)
            it.draw(canvas)
        }
        paint.textSize = minOf(unit, row) * 0.45f
        letters.forEachIndexed { i, line -> line.forEachIndexed { j, letter ->
            val x = (j + 0.7f) * unit
            val y = (i + 0.72f) * row
            val active = i == 2 && j == 0
            paint.color = if (active) p.accent else if (i == 2 && j == 7) p.soft else p.card
            canvas.drawRoundRect(x - unit * 0.435f, y - row * 0.42f, x + unit * 0.435f,
                y + row * 0.42f, row * 0.15f, row * 0.15f, paint)
            paint.color = if (active) p.onAccent else p.ink
            canvas.drawText(keyFace(letter), x, y - (paint.ascent() + paint.descent()) / 2, paint)
        } }
    }
}
