package org.eimg.mboard.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import org.eimg.mboard.R
import org.eimg.mboard.speech.ReadingVoices

class Help : MBoardActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        when (intent.getStringExtra(GUIDE)) {
            TYPING -> page(TYPING) { typingTips() }
            TRANSLATION -> page(TRANSLATION) { translationTips() }
            PRIVACY -> page(PRIVACY) { privacy() }
            CREDITS -> page(CREDITS) { credits() }
            else -> page("Help & Info") { contents() }
        }
    }

    private fun LinearLayout.contents() {
        val mark = brandBadge(radius = 22)
        item(mark, 12, dp(68), dp(68))
        (mark.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
        item(label("MBoard", 22f, colors.ink, true).apply { gravity = Gravity.CENTER })
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        item(label("Version $version", 14f, colors.muted).apply { gravity = Gravity.CENTER }, 2)
        group {
            guideRow(TRANSLATION, R.drawable.ic_translate)
            guideRow(TYPING, R.drawable.ic_keyboard)
        }
        group("Support") {
            val email = "eimg@fairwayweb.com"
            item(row().apply {
                weighted(settingRow(email) { external(Intent.ACTION_SENDTO, "mailto:$email") })
                addView(action("Copy") { copyPrivate(email) }.apply {
                    contentDescription = "Copy email address"
                    background = ripple(0)
                })
            }, 0)
            item(settingRow("GitHub Issues  ↗") {
                external(Intent.ACTION_VIEW, "https://github.com/eimg/mboard/issues")
            }, 0)
        }
        item(label("GitHub တွင် လူတိုင်းမြင်နိုင်၍ ကိုယ်ရေးအချက်အလက် မထည့်ပါနှင့်။",
            13f, colors.muted).apply {
            setPaddingRelative(dp(12), 0, dp(12), 0)
        })
        group {
            guideRow(PRIVACY)
            guideRow(CREDITS)
        }
    }

    private fun external(action: String, uri: String) {
        runCatching { startActivity(Intent(action, Uri.parse(uri))) }.onFailure {
            Toast.makeText(this, "ဖွင့်နိုင်သော app မရှိပါ။", Toast.LENGTH_SHORT).show()
        }
    }

    private fun LinearLayout.guideRow(name: String, icon: Int = 0) {
        item(settingRow(name, icon = icon, kind = RowKind.PAGE) {
            startActivity(Intent(context, Help::class.java).putExtra(GUIDE, name))
        }, 0)
    }

    private fun LinearLayout.step(heading: String, detail: String, vararg examples: String) {
        item(column().apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = tile(colors.card, 16)
            item(label(heading, 17f, colors.ink, true), 0)
            item(label(detail, 16f).apply { setLineSpacing(dp(7).toFloat(), 1f) })
            for (example in examples) item(label(example, 16f, colors.accent))
        }, 12)
    }

    private fun LinearLayout.typingTips() {
        step("အစားထိုးအက္ခရာ",
            "ခလုတ်ကို ခဏဖိထားပြီး လွှတ်ရင် အစားထိုးအက္ခရာ ရပါမယ်။ ကြာကြာဖိထားရင် ရွေးချယ်စရာတွေ ပေါ်လာပါမယ်။ လိုချင်တဲ့ အက္ခရာပေါ်ကို ဆွဲပြီး လွှတ်ပါ။",
            "က → ဥ")
        step("ပါဌ်ဆင့် ရိုက်ရန်",
            "အသတ် ( ် ) ၏ အစားထိုးအက္ခရာဖြစ်သော ( ္ ) ကိုသုံးပါ။ Shift + ် ကို နှိပ်ပါ။ ဒါမှမဟုတ် ် ကို ခဏဖိပြီး လွှတ်ပါ။",
            "က + ◌္ + က → က္က", "ေ + က + ျ + ာ + ့ → ကျော့", "ုံ ကို ဖိပြီးလွှတ်ပါ → င်္")
        step("Cursor ရွှေ့ရန်", "Space ကို ဖိထားပြီး ဘယ်ညာ ရွှေ့ပါ။", "← Space →")
        step("စာရွေးရန်",
            "MBoard လိုဂိုမှ Text editing ကို ဖွင့်ပါ။ Select ကို နှိပ်ပြီး မြားခလုတ်များဖြင့် စာရွေးပါ။ မြားနှစ်ထပ်ကို နှိပ်လျှင် စကားလုံးတစ်လုံးစီ ရွှေ့နိုင်ပါသည်။")
        step("Double-tap Space",
            "စာလုံးတစ်လုံးရိုက်ပြီး Space ကို နှစ်ချက်နှိပ်လျှင် အင်္ဂလိပ်စာအတွက် Full Stop နှင့် Space၊ မြန်မာစာအတွက် ပုဒ်မနှင့် Space ကို ရရှိပါမည်။",
            "Hello → Hello. ␣", "ဟုတ်ကဲ့ → ဟုတ်ကဲ့။ ␣")
        step("အသံဖြင့် စာရေးရန်",
            "မိုက်ခရိုဖုန်း အသုံးပြုခွင့် လိုပါက MBoard တွင် “မိုက်ခရိုဖုန်း အသုံးပြုခွင့် ပေးရန်” ကို နှိပ်ပါ။ ကီးဘုတ်၏ မိုက်ခရိုဖုန်းခလုတ်ကို နှိပ်၍ ပြောပါ။ ခဏနားလျှင် စာကို အလိုအလျောက် ထည့်ပေးပါမည်။ စောစောရပ်လိုလျှင် အသံလှိုင်းကို နှိပ်ပါ။ ပယ်ဖျက်ရန် ဖိထားပါ။ ထည့်လိုက်သည့်စာကို ပြန်ဖျက်ရန် Undo ကို နှိပ်ပါ။ စာရိုက်ထားလျှင် သို့မဟုတ် စာရိုက်မည့်နေရာ ပြောင်းထားလျှင် ထည့်လိုသည့်နေရာကို တို့ပြီး “စာထည့်ရန်” ကို နှိပ်ပါ။ စာအပြည့်အစုံကို ကြည့်ရန် “စာထည့်ရန်” ကို ဖိထားပါ။")
        step("Translate Draft",
            "MBoard → Translation တွင် မော်ဒယ်ကို ပြင်ဆင်ပါ။ စာမရွေးဘဲ စာအဆုံးတွင် တစ်ချက်တို့ပြီး မိုက်ခရိုဖုန်းဘေးမှ Translate Draft ကို နှိပ်ပါ။ ဘာသာပြန်ချက်ကို စစ်ဆေးပြီး Replace သို့မဟုတ် Add below ကို နှိပ်ပါ။")
        step("Read in Burmese",
            "ကူးထားသောစာကို မြန်မာလို ဘာသာပြန်ရန် MBoard လိုဂိုကို နှိပ်ပြီး Read in Burmese ကို ရွေးပါ။ Translate Draft ကို ဖိထား၍လည်း ရပါသည်။ ဘာသာပြန်ချက်ကို နားထောင်ရန် “အသံထွက်ဖတ်ပြပါ” ကို နှိပ်ပါ။")
        step("Read Aloud",
            "ရေးထားသောစာကို နားထောင်ရန် စပီကာပုံကို နှိပ်ပါ။ ကူးထားသောစာကို နားထောင်လိုပါက ကလစ်ဘုတ်ပုံကို နှိပ်ပါ။ ဖတ်နှုန်းကို ရွေးပြီး ▶ ကို နှိပ်ပါ။ ဘာသာပြန်မော်ဒယ် မလိုပါ။")
        guideRow(TRANSLATION, R.drawable.ic_translate)
        step("ဘာသာစကားပြောင်းရန်",
            "ကမ္ဘာလုံးပုံကို နှိပ်ပါ။ ဒါမှမဟုတ် Space ပေါ်တွင် ဘယ်ညာ အမြန်ဆွဲပါ။ အခြားကီးဘုတ် ရွေးရန် ကမ္ဘာလုံးပုံကို ဖိထားပါ။ အင်္ဂလိပ်စာလုံးကြီး ဆက်တိုက်ရိုက်ရန် Shift ကို နှစ်ချက်နှိပ်ပါ။")
        step("မြန်မာကီးဘုတ်သာ သုံးရန်",
            "MBoard လိုဂိုကို နှိပ်ပြီး English keyboard ကို ပိတ်ပါ။ ပြန်ဖွင့်ရန် ထိုနေရာကိုပင် နှိပ်ပါ။ အခြားကီးဘုတ်သို့ ပြောင်းရန် Select keyboard ကို နှိပ်ပါ။")
        step("သိမ်းထားသောစာများ",
            "MBoard → Keyboard Preferences → Saved Text တွင် စာများကို သိမ်းထားနိုင်ပါသည်။ ကီးဘုတ်ပေါ်ရှိ စာညှပ်ပုံကို နှိပ်ပြီး ထည့်လိုသောစာကို တို့ပါ။ စာအပြည့်အစုံကို ကြည့်ရန် ဖိထားပါ။")
        step("Emoji နှင့် Themes",
            "ပုဒ်ဖြတ်ခလုတ် (၊ သို့မဟုတ် ,) ကို ဖိပြီးလွှတ်လျှင် Emoji ပွင့်လာပါမည်။ အောက်တန်းရှိ ပုံများကို နှိပ်ပြီး အမျိုးအစား ရွေးနိုင်ပါသည်။ အသားအရောင် ပြောင်းရန် Emoji ကို ဖိထားပါ။ မြန်မာလိုဖြစ်စေ၊ အင်္ဂလိပ်လိုဖြစ်စေ ရှာနိုင်ပါသည်။ ကီးဘုတ်အရောင် ပြောင်းရန် MBoard လိုဂိုကို နှိပ်ပြီး Keyboard themes ကို ရွေးပါ။ အမြင့်ညှိရန် Resize keyboard ကို ရွေးပါ။ လက်ရှိဘာသာစကား၏ ကီးစာလုံးအရွယ်အစားကို ညှိရန် Key label size ကို ရွေးပါ။")
        step("စာလုံးအကြံပြုမှု",
            "အကြံပြုထားသော စာလုံးကို နှိပ်၍ ရွေးပါ။ မူလစာလုံးပေါင်းအတိုင်း ထားလိုလျှင် မျက်တောင်အတွင်းရှိ စာလုံးကို ရွေးပါ။ တွက်ချက်ရန် ညီမျှခြင်းအမှတ်အသားအထိ ရိုက်ပါ။",
            "၃×4=")
        step("ခလုတ်နှိပ်သံနှင့် တုန်ခါမှု",
            "MBoard → Keyboard Preferences တွင် ဖွင့်ပါ။ ဖုန်း၏ အသံနှင့် တုန်ခါမှု ဆက်တင်များကိုလည်း စစ်ဆေးပါ။")
    }

    private fun LinearLayout.translationTips() {
        step("ကီးဘုတ်တွင် ပြရန်",
            "Translate Draft နှင့် Read in Burmese ကို ပြရန် သို့မဟုတ် ဖျောက်ရန် MBoard → Translation → Show translation in keyboard ကို သုံးပါ။")
        step("English ဘာသာပြန်စနစ်",
            "MBoard → Translation တွင် Download Model (424 MB) ကို နှိပ်ပါ။ ခဏရပ်ရန် Pause ကို နှိပ်ပါ။ ဆက်လက်ရယူရန် Resume Download ကို နှိပ်ပါ။ ရယူပြီးပါက အင်တာနက်မလိုဘဲ ဘာသာပြန်နိုင်ပါသည်။")
        step("အခြားဘာသာစကားများ",
            "ဘာသာပြန်ချက်အပေါ်ရှိ ဘာသာစကားကို နှိပ်၍ ရွေးပါ။ လိုအပ်ပါက Download ကို နှိပ်ပါ။ Google ML Kit က အင်္ဂလိပ်မှတစ်ဆင့် ဖုန်းပေါ်တွင် ဘာသာပြန်ပေးပါသည်။")
        step("ဘာသာပြန်ခြင်း",
            "အသံဖြင့်ဖြစ်စေ၊ ကီးဘုတ်ဖြင့်ဖြစ်စေ စာရေးပါ။ စာမရွေးဘဲ စာအဆုံးတွင် မိုက်ခရိုဖုန်းဘေးမှ Translate Draft ကို နှိပ်ပါ။ MSpeech တွင် သိမ်းထားသော စာကိုလည်း Translate နှိပ်ပြီး ဘာသာပြန်နိုင်ပါသည်။")
        step("MSpeech ဘာသာပြန်ချက် သိမ်းရန်",
            "Save translation with note ကို နှိပ်ပါ။ အလိုအလျောက် သိမ်းလိုပါက MBoard → Translation → Automatically save note translations ကို ဖွင့်ပါ။ မသေချာသော ဘာသာပြန်ချက်များကို ကိုယ်တိုင် စစ်ဆေးပြီး သိမ်းပါ။")
        step("မြန်မာလို ဖတ်ရန်",
            "ဘာသာပြန်လိုသောစာကို Copy လုပ်ပြီး MBoard လိုဂိုကို နှိပ်ပါ။ Read in Burmese ကို ရွေးပါ။ Translate Draft ကို ဖိထား၍လည်း ဘာသာပြန်နိုင်သည်။ ဘာသာပြန်ချက်ကို နားထောင်ရန် “အသံထွက်ဖတ်ပြပါ” ကို နှိပ်ပါ။ မူရင်းဘာသာစကား မှားနေလျှင် အပေါ်ရှိ ဘာသာစကားကို နှိပ်ပြီး ပြင်ပါ။")
        step("ကန့်သတ်ချက်", "တစ်ကြိမ်လျှင် စာလုံးရေ ၂၀၀၀ နှင့် ဖိုင်အရွယ်အစား 32 KiB အထိသာ လက်ခံပါသည်။")
        step("သတိပြုရန်", "ဘာသာပြန်ရာတွင် လွဲချော်မှုများ ရှိနိုင်ပါသည်။ ဖတ်ရှုစစ်ဆေးပြီးမှသာ အသုံးပြုသင့်ပါသည်။")
        step("စာဆုံးရှုံးမှု",
            "အောက်မှာထည့်ပါ (Add below) ကို နှိပ်လျှင် မူရင်းစာအောက်တွင် တစ်ကြောင်းခြား၍ ထည့်ပေးပါမည်။ အစားထိုးပါ (Replace) ဖြင့် အစားထိုးပြီးနောက် Undo ပေါ်လာလျှင် မူလစာကို ပြန်ယူနိုင်ပါသည်။ Undo မရနိုင်သည့်အခါ မူရင်းစာ ဆုံးရှုံးနိုင်ပါသည်။")
    }

    private fun LinearLayout.privacy() {
        step("MBoard for Android",
            "You do not need an account. For privacy questions or requests, email eimg@fairwayweb.com. " +
                "We use your address and message to handle support requests. GitHub issues are public.")
        step("Typing",
            "Typing and dictation work offline. MBoard has no ads and does not log keystrokes. " +
                "It reads nearby text to compose words and suggest completions. It skips composition and suggestion reads in password and private fields. If you start dictation in a private text field, MBoard checks context for insertion and Undo.")
        step("Data on your device",
            "MBoard stores your settings, shortcuts and recent emoji on this device. Word learning is off by default. " +
                "You can delete shortcuts, learned words and recent emoji in Keyboard Preferences. " +
                "You can remove the resized copy of your keyboard photo in Themes. MBoard excludes its data from Android backups.")
        step("Quick Paste",
            "While the keyboard is open in an eligible field, Quick Paste checks the copy time, text type and sensitivity flag. " +
                "Tap Paste to insert copied text. MBoard temporarily keeps edit context for Undo and has no clipboard history. " +
                "Turn off Quick Paste in the logo menu or Keyboard Preferences.")
        step("Saved Text",
            "MBoard saves only the items you choose to keep on this device. Paste to save lets you review copied text first. " +
                "MBoard checks nearby text and temporarily remembers replaced text for Undo while the panel is open. " +
                "Delete entries in Keyboard Preferences → Saved Text. Copies already inserted in other apps remain there.")
        step("Dictation and voice notes",
            "MBoard converts speech to text on this device and does not save audio files. " +
                "MSpeech Lite automatically saves the text when you pause or stop. You can delete individual notes or clear your history. " +
                "Keyboard dictation stays out of this history.")
        step("Read Aloud voices",
            "Optional downloads contact GitHub and its file delivery service, which receive a file request and your IP address. Samples and playback run offline. No text or audio is sent.")
        step("Downloads and Google ML Kit",
            "MBoard uses internet access to download the English and Burmese model from Hugging Face and additional language packs from Google. " +
                "ML Kit identifies copied languages and translates other languages through English on your device. " +
                "Download providers receive your IP address and file requests over HTTPS. Google receives SDK usage and diagnostics, including app and device details, installation identifiers, detected and selected languages, text sizes, timing and errors. " +
                "Your text and translation results stay on this device.")
        step("Translation and sharing",
            "Translation and Burmese speech run on this device. MBoard reads clipboard text when you choose Paste or Read in Burmese. Read Aloud keeps no audio or text history. " +
                "Copy puts text on the system clipboard. Share sends it to the app you choose. The app you type into receives inserted text.")
        step("Keeping and deleting data",
            "MBoard uses private Android app storage. Turning off learning keeps existing words. Deleting a note removes its translations. Removing a model keeps saved text. " +
                "To erase all local MBoard data, clear app storage in Android Settings or uninstall MBoard. This leaves copies you shared and provider records outside the app.")
    }

    private fun LinearLayout.credits() {
        title("Freococo MyanmarTranslator 210M Pro")
        note("Revision  " + org.eimg.mboard.translation.ModelPack.REVISION.take(12) + "  ·  Apache 2.0")
        title("Nara Mini v1 · Nara contributors")
        note("Htet Myat, Shoon, Thazin and Ko Banyar. MBoard uses mixed INT4/INT8 quantization and windowed inference for mobile playback.")
        item(action("YeeNyunn/nara-mini-v1 ↗") { external(Intent.ACTION_VIEW, ReadingVoices.ORIGINAL) })
        item(action("Nara Audio ↗") { external(Intent.ACTION_VIEW, "https://naraaudio.app") })
        item(action("MBoard voice packs · GitHub ↗") {
            external(Intent.ACTION_VIEW, ReadingVoices.RELEASES + "tag/" + ReadingVoices.VERSION)
        })
        title("Open-source licenses")
        assets.list("licenses").orEmpty().sorted().forEach { file ->
            item(action(file.substringBeforeLast('.').replace('-', ' ')) { openNotice(file) })
        }
    }

    // Some runtime notices span thousands of lines. Lay out only the visible paragraphs.
    private fun openNotice(file: String) {
        val list = ListView(this).apply {
            divider = null
            setPadding(dp(20), dp(12), dp(20), dp(12))
            clipToPadding = false
        }
        val window = AlertDialog.Builder(this).setTitle(file.substringBeforeLast('.'))
            .setView(list).setPositiveButton("Close", null).show()
        reader.execute {
            val pages = runCatching {
                assets.open("licenses/$file").bufferedReader().useLines { lines ->
                    lines.chunked(14).map { it.joinToString("\n") }.toList()
                }
            }.getOrElse { listOf("Could not open this notice.") }
            runOnUiThread {
                if (isFinishing || isDestroyed || !window.isShowing) return@runOnUiThread
                list.adapter = object : BaseAdapter() {
                    override fun getCount() = pages.size
                    override fun getItem(position: Int) = pages[position]
                    override fun getItemId(position: Int) = position.toLong()
                    override fun areAllItemsEnabled() = false
                    override fun isEnabled(position: Int) = false
                    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View =
                        (recycled as? TextView ?: label("", 13f)).apply { text = getItem(position) }
                }
            }
        }
    }

    companion object {
        internal const val GUIDE = "guide"
        internal const val TRANSLATION = "ကီးဘုတ်တွင် ဘာသာပြန်ခြင်း"
        private const val TYPING = "Typing Tips"
        private const val PRIVACY = "Privacy Policy"
        internal const val CREDITS = "Credits and Licenses"
        private val reader = Executors.newSingleThreadExecutor()
    }
}
