package com.daftari.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

internal class ScState(
    val context: Context,
    val settings: Settings,
    initialDocs: List<CalcDoc>,
    initialId: String
) {
    var docs by mutableStateOf(initialDocs)
    var curId by mutableStateOf(
        if (initialDocs.any { it.id == initialId }) initialId else (initialDocs.firstOrNull()?.id ?: "d1")
    )

    var entry by mutableStateOf("")
    var op by mutableStateOf("+")
    /** السطر الجاي يبدأ عملية مستقلة من عنده (بعد ↵ أو الدوسة التانية على =). */
    var groupStart by mutableStateOf(false)
    /** الناتج مثبّت في الشريط بعد =، فالدوسة التانية على = بتنزل سطر جديد. */
    var pinned by mutableStateOf(false)
    var deg by mutableStateOf(true)
    var kbMode by mutableStateOf(false)
    var soundOn by mutableStateOf(true)
    var soundSet by mutableStateOf(CalcStore.sound(context))
    var gain by mutableStateOf(CalcStore.gain(context))
    var skinId by mutableStateOf(CalcStore.skin(context))
    var mode by mutableStateOf(CalcStore.mode(context))
    var custom by mutableStateOf(CalcStore.custom(context))

    var collapsed by mutableStateOf(false)
    var drawer by mutableStateOf(false)
    var menu by mutableStateOf(false)
    var settingsDlg by mutableStateOf(false)
    var aboutDlg by mutableStateOf(false)
    var backupDlg by mutableStateOf(false)
    var full by mutableStateOf(false)

    var renameId by mutableStateOf("")
    var renameText by mutableStateOf("")
    var labelFor by mutableStateOf(-1)
    var labelText by mutableStateOf("")
    var history by mutableStateOf<List<String>>(emptyList())

    var undoStack by mutableStateOf<List<List<CalcLine>>>(emptyList())
    var redoStack by mutableStateOf<List<List<CalcLine>>>(emptyList())

    val skin: CalcSkin get() = calcSkin(skinId)

    val index: Int
        get() {
            val i = docs.indexOfFirst { it.id == curId }
            return if (i < 0) 0 else i
        }

    val doc: CalcDoc
        get() = docs.getOrNull(index)
            ?: CalcDoc("d1", "ورقة", System.currentTimeMillis(), emptyList(), 0.0)

    fun toast(m: String) {
        ToastCompat.show(context, m)
    }

    fun tap() {
        if (settings.buttonSound && soundOn) CalcSound.play(soundSet, gain)
    }

    fun total(): Double = cTapeTotal(doc.lines)

    /** سطور العرض: سطور المجموع بتتحسب من جديد كل مرة. */
    fun view(): List<CalcLine> {
        val out = ArrayList<CalcLine>(doc.lines.size)
        var acc = 0.0
        var first = true
        for (l in doc.lines) {
            if (l.total) {
                out.add(l.copy(text = Calc.format(acc), op = l.op.ifBlank { "+" }))
            } else {
                out.add(l)
                val v = Calc.tryEvaluate(l.text) ?: 0.0
                acc = if (first || l.start) v else cApplyOp(acc, l.op, v)
                first = false
            }
        }
        return out
    }

    /** مجموع العملية الحالية بس (من آخر سطر مستقل لحد الآخر). */
    fun groupTotal(): Double {
        val lines = doc.lines
        var from = 0
        for (i in lines.indices) {
            if (lines[i].start) from = i
        }
        return cTapeTotal(lines.drop(from))
    }

    fun commit(next: List<CalcDoc>) {
        docs = next
        CalcDocs.save(context, next)
    }

    fun pushLines(next: List<CalcLine>) {
        val i = index
        val list = ArrayList(docs)
        list[i] = list[i].copy(lines = next, at = System.currentTimeMillis())
        commit(list)
    }

    fun save(next: List<CalcLine>, undoable: Boolean = true) {
        if (undoable) {
            undoStack = (undoStack + listOf(doc.lines)).takeLast(60)
            redoStack = emptyList()
        }
        pushLines(next)
    }

    fun setMemory(v: Double) {
        val i = index
        val list = ArrayList(docs)
        list[i] = list[i].copy(memory = v)
        commit(list)
    }

    fun pendingValue(): Double {
        val txt = entry.trim()
        if (txt.isEmpty()) return if (groupStart) 0.0 else total()
        return Calc.tryEvaluate(txt) ?: total()
    }

    fun liveText(): String {
        val txt = entry.trim()
        if (txt.isEmpty()) return if (groupStart) scTape(0.0) else scTape(total())
        val v = Calc.tryEvaluate(txt) ?: return "…"
        // ٥٫٣٥: النتيجة الحيّة بتكمّل على اللي فات — 5+6 ← 11، +3 ← 14، +30 ← 41
        if (pinned || groupStart || doc.lines.isEmpty()) return scTape(v)
        return scTape(cApplyOp(total(), op, v))
    }

    /** كتابة رقم أو نقطة أو علامة: لو الناتج مثبّت، الكتابة بتبدأ عملية جديدة. */
    fun type(ch: String) {
        tap()
        if (pinned) {
            pinned = false
            groupStart = true
            entry = ""
        }
        entry = entry + ch
    }

    fun pressOp(sym: String) {
        tap()
        val txt = entry.trim()
        if (txt.isNotEmpty()) {
            if (Calc.tryEvaluate(txt) == null) {
                toast("التعبير لسه ناقص")
                return
            }
            save(doc.lines + CalcLine(op, txt, start = groupStart))
            groupStart = false
            entry = ""
        }
        op = sym
        pinned = false
    }

    /**
     * «=» بعمليتين: أول دوسة بتحسب وتثبّت الناتج كسطر مجموع؛
     * الدوسة التانية بعد الناتج بتنزل سطر جديد بعملية مستقلة.
     */
    fun pressEquals() {
        if (pinned) {
            newLine()
            return
        }
        tap()
        val txt = entry.trim()
        if (txt.isNotEmpty()) {
            val v = Calc.tryEvaluate(txt)
            if (v == null) {
                toast("التعبير مش مكتمل")
                return
            }
            val next = doc.lines + CalcLine(op, txt, start = groupStart)
            groupStart = false
            val sum = cTapeTotal(next)
            save(next + CalcLine(op, Calc.format(sum), "", true))
            history = (listOf(cPrettyText(txt) + " = " + scTape(sum)) + history).take(20)
            entry = ""
            op = "+"
            pinned = true
        } else if (doc.lines.isNotEmpty()) {
            if (!doc.lines.last().total) {
                save(doc.lines + CalcLine(op, Calc.format(total()), "", true))
            }
            pinned = true
        }
    }

    /** سطر جديد: يقفل مجموعة الحساب اللي فاتت بمجموعها ويبدأ عملية مستقلة. */
    fun newLine() {
        tap()
        val txt = entry.trim()
        if (txt.isNotEmpty()) {
            if (Calc.tryEvaluate(txt) == null) {
                toast("التعبير لسه ناقص")
                return
            }
            val next = doc.lines + CalcLine(op, txt, start = groupStart)
            val sum = cTapeTotal(next)
            save(next + CalcLine(op, Calc.format(sum), "", true))
        } else if (doc.lines.isNotEmpty() && !doc.lines.last().total) {
            save(doc.lines + CalcLine(op, Calc.format(total()), "", true))
        }
        entry = ""
        op = "+"
        groupStart = true
        pinned = false
    }

    fun pressAc() {
        tap()
        entry = ""
        op = "+"
        groupStart = false
        pinned = false
        save(emptyList())
    }

    fun pressBack() {
        tap()
        pinned = false
        if (entry.isNotEmpty()) {
            entry = entry.dropLast(1)
        } else if (doc.lines.isNotEmpty()) {
            groupStart = false
            save(doc.lines.dropLast(1))
        }
    }

    fun pressMemory(which: String) {
        tap()
        val base = pendingValue()
        when (which) {
            "M+" -> setMemory(doc.memory + base)
            "M−" -> setMemory(doc.memory - base)
            "MC" -> setMemory(0.0)
            else -> {
                entry = Calc.format(doc.memory)
                toast("الذاكرة: " + scTape(doc.memory))
            }
        }
    }

    fun unary(kind: String) {
        tap()
        val txt = entry.trim()
        val base = if (txt.isEmpty()) total() else (Calc.tryEvaluate(txt) ?: return)
        val r: Double = when (kind) {
            "sin" -> if (deg) Math.sin(Math.toRadians(base)) else Math.sin(base)
            "cos" -> if (deg) Math.cos(Math.toRadians(base)) else Math.cos(base)
            "tan" -> if (deg) Math.tan(Math.toRadians(base)) else Math.tan(base)
            "log" -> {
                if (base <= 0.0) {
                    toast("اللوغاريتم للأرقام الأكبر من صفر")
                    return
                }
                Math.log10(base)
            }
            "ln" -> {
                if (base <= 0.0) {
                    toast("اللوغاريتم للأرقام الأكبر من صفر")
                    return
                }
                Math.log(base)
            }
            "sqrt" -> {
                if (base < 0.0) {
                    toast("مفيش جذر لرقم سالب")
                    return
                }
                Math.sqrt(base)
            }
            "sq" -> base * base
            "inv" -> {
                if (base == 0.0) {
                    toast("مينفعش القسمة على صفر")
                    return
                }
                1.0 / base
            }
            "fact" -> cFact(base) ?: run {
                toast("المضروب للأعداد الصحيحة الموجبة")
                return
            }
            else -> base
        }
        val r2 = r.coerceIn(-1.0e15, 1.0e15)
        entry = Calc.format(r2)
        pinned = false
        history = (listOf(kind + "(" + scTape(base) + ") = " + scTape(r2)) + history).take(20)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.last()
        undoStack = undoStack.dropLast(1)
        redoStack = redoStack + listOf(doc.lines)
        pushLines(prev)
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val next = redoStack.last()
        redoStack = redoStack.dropLast(1)
        undoStack = undoStack + listOf(doc.lines)
        pushLines(next)
    }

    // ------------------------------------------------------------- المستندات

    fun switchTo(id: String) {
        curId = id
        CalcDocs.setCurrentId(context, id)
        undoStack = emptyList()
        redoStack = emptyList()
        entry = ""
        op = "+"
        groupStart = false
        pinned = false
    }

    fun addDoc() {
        val n = docs.size + 1
        val id = "d" + System.currentTimeMillis().toString().takeLast(9)
        val list = ArrayList(docs)
        list.add(CalcDoc(id, "ورقة $n", System.currentTimeMillis(), emptyList(), 0.0))
        commit(list)
        switchTo(id)
        toast("ورقة جديدة")
    }

    fun renameDoc(id: String, name: String) {
        val list = ArrayList(docs)
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        list[i] = list[i].copy(name = name, at = System.currentTimeMillis())
        commit(list)
    }

    fun deleteDoc(id: String) {
        if (docs.size <= 1) {
            toast("ما ينفعش تمسح آخر ورقة — امسح الشريط بس")
            val list = ArrayList(docs)
            if (list.isNotEmpty()) {
                list[0] = list[0].copy(lines = emptyList(), at = System.currentTimeMillis())
                commit(list)
            }
            return
        }
        val list = ArrayList(docs)
        list.removeAll { it.id == id }
        commit(list)
        if (curId == id) switchTo(list.first().id)
    }

    fun importText(name: String, text: String) {
        val lines = ArrayList<CalcLine>()
        for (raw in text.split("\n")) {
            val t = raw.trim()
            if (t.isEmpty()) continue
            if (Calc.tryEvaluate(t) != null) lines.add(CalcLine("+", t))
        }
        val id = "d" + System.currentTimeMillis().toString().takeLast(9)
        val list = ArrayList(docs)
        val label = name.trim().ifBlank { "مستند" }
        list.add(CalcDoc(id, label.take(30), System.currentTimeMillis(), lines, 0.0))
        commit(list)
        switchTo(id)
        toast("اتضاف: $label (" + lines.size + " سطر)")
    }
}
