package de.oerlive.tv

import android.app.Activity
import android.app.AlertDialog
import android.app.UiModeManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import kotlin.math.abs

data class Channel(val name: String, val url: String)

/**
 * Live-TV der Öffentlich-Rechtlichen.
 *
 * Fernbedienung:
 *   ▲ / Kanal+      nächster Sender
 *   ▼ / Kanal-      vorheriger Sender
 *   ◀               zuletzt gesehener Sender (Zapping zurück)
 *   ▶               Info-Leiste einblenden
 *   OK / Menü       Senderliste öffnen
 *   0–9             Sendernummer direkt eingeben
 *   Play/Pause      anhalten / weiter
 *   Zurück          Liste schließen, sonst 2× drücken zum Beenden
 *
 * In der Senderliste:
 *   ▶               Sender aufnehmen, dann ▲▼ verschieben, OK = ablegen
 *
 * Handy (Touch):
 *   nach oben/unten wischen   Sender umschalten
 *   nach rechts wischen       zuletzt gesehener Sender
 *   tippen                    Senderliste öffnen/schließen
 *   Liste: tippen = einschalten, lange drücken = aufnehmen, dann Zielplatz antippen
 */
class MainActivity : Activity() {

    private lateinit var channels: MutableList<Channel>
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var panelHint: TextView
    private var moveMode = false
    private var movingPos = -1
    private lateinit var allChannels: List<Channel>
    private val hidden = mutableSetOf<String>()
    private var isTv = true
    private var player: ExoPlayer? = null

    private lateinit var playerView: PlayerView
    private lateinit var spinner: ProgressBar
    private lateinit var errorText: TextView
    private lateinit var numberInput: TextView
    private lateinit var infoBanner: LinearLayout
    private lateinit var infoNumber: TextView
    private lateinit var infoName: TextView
    private lateinit var channelPanel: LinearLayout
    private lateinit var channelList: ListView

    private var current = 0
    private var previous = 0
    private var retries = 0
    private var digits = ""
    private var lastBackPress = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { infoBanner.visibility = View.GONE }
    private val commitNumber = Runnable { commitDigits() }
    private val retry = Runnable { player?.let { it.prepare(); it.play() } }

    private val prefs by lazy { getSharedPreferences("oerlive", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        playerView = findViewById(R.id.player)
        spinner = findViewById(R.id.spinner)
        errorText = findViewById(R.id.errorText)
        numberInput = findViewById(R.id.numberInput)
        infoBanner = findViewById(R.id.infoBanner)
        infoNumber = findViewById(R.id.infoNumber)
        infoName = findViewById(R.id.infoName)
        channelPanel = findViewById(R.id.channelPanel)
        channelList = findViewById(R.id.channelList)
        panelHint = findViewById(R.id.panelHint)

        isTv = (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature("amazon.hardware.fire_tv")
        findViewById<TextView>(R.id.infoHint).text =
            if (isTv) "▲▼ umschalten   OK Senderliste   ◀ letzter Sender"
            else "↑↓ wischen umschalten   Tippen Senderliste"

        allChannels = loadChannels()
        prefs.getString("hidden", null)?.split("\n")?.filter { it.isNotBlank() }?.let { hidden.addAll(it) }
        channels = applySavedOrder(allChannels).filter { it.name !in hidden }.toMutableList()
        if (channels.isEmpty()) { hidden.clear(); channels = allChannels.toMutableList() }
        current = indexOfName(prefs.getString("currentName", null), 0)
        previous = indexOfName(prefs.getString("previousName", null), current)

        adapter = ArrayAdapter(this, R.layout.item_channel, android.R.id.text1, ArrayList(labels()))
        channelList.adapter = adapter
        channelList.onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
            if (moveMode) {
                // Touch: aufgenommenen Sender auf den angetippten Platz legen
                moveItem(movingPos, pos)
                setMoveMode(false)
            } else {
                hideChannelList()
                tune(pos)
            }
        }
        channelList.onItemLongClickListener = AdapterView.OnItemLongClickListener { _, _, pos, _ ->
            if (!moveMode) showActions(pos)
            true
        }

        // Beenden-Knopf in der Senderliste (nur am Handy; am TV beendet 2× Zurück)
        findViewById<TextView>(R.id.exitButton).apply {
            visibility = if (isTv) View.GONE else View.VISIBLE
            setOnClickListener { finish() }
        }

        setupTouch()
    }

    // ---------------------------------------------------------------- Touch (Handy)

    private fun setupTouch() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (channelPanel.visibility == View.VISIBLE) hideChannelList() else showChannelList()
                return true
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (channelPanel.visibility == View.VISIBLE) return false
                return when {
                    abs(vy) > abs(vx) && abs(vy) > 600 -> {
                        tune(if (vy < 0) current + 1 else current - 1); true
                    }
                    abs(vx) > abs(vy) && vx > 600 -> {
                        tune(previous); true
                    }
                    else -> false
                }
            }
        })
        playerView.setOnTouchListener { _, e -> detector.onTouchEvent(e) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /** Vollbild: Status- und Navigationsleiste ausblenden (am Handy per Wischen vom Rand zurückholbar). */
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    override fun onStart() {
        super.onStart()
        val p = ExoPlayer.Builder(this).build()
        // Untertitel grundsätzlich aus (manche Sender liefern sie standardmäßig mit)
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        p.addListener(playerListener)
        playerView.player = p
        player = p
        tune(current, remember = false)
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        playerView.player = null
        player?.release()
        player = null
    }

    // ---------------------------------------------------------------- Sender

    private fun loadChannels(): List<Channel> {
        val json = assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONArray(json)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Channel(o.getString("name"), o.getString("url"))
        }
    }

    /** Gespeicherte Reihenfolge anwenden; neue Sender aus channels.json kommen ans Ende. */
    private fun applySavedOrder(list: List<Channel>): MutableList<Channel> {
        val saved = prefs.getString("order", null)?.split("\n") ?: return list.toMutableList()
        val byName = list.associateBy { it.name }
        val result = saved.mapNotNull { byName[it] }.distinct().toMutableList()
        list.filter { it !in result }.forEach { result.add(it) }
        return result
    }

    private fun indexOfName(name: String?, fallback: Int): Int {
        val i = channels.indexOfFirst { it.name == name }
        return if (i >= 0) i else fallback.coerceIn(0, channels.lastIndex)
    }

    private fun saveState() {
        prefs.edit()
            .putString("order", channels.joinToString("\n") { it.name })
            .putString("currentName", channels[current].name)
            .putString("previousName", channels[previous].name)
            .putString("hidden", hidden.joinToString("\n"))
            .apply()
    }

    private fun tune(index: Int, remember: Boolean = true) {
        if (channels.isEmpty()) return
        val target = ((index % channels.size) + channels.size) % channels.size
        if (remember && target != current) previous = current
        current = target
        retries = 0
        saveState()

        handler.removeCallbacks(retry)
        errorText.visibility = View.GONE

        val item = MediaItem.Builder()
            .setUri(channels[current].url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        player?.apply {
            stop()
            setMediaItem(item)
            prepare()
            playWhenReady = true
        }
        showInfo()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            spinner.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
            if (state == Player.STATE_READY) {
                retries = 0
                errorText.visibility = View.GONE
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            spinner.visibility = View.GONE
            // Live-Fenster verpasst (z. B. nach langer Pause): einfach neu ansetzen
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            if (retries < 3) {
                retries++
                errorText.text = "${channels[current].name} ist gerade nicht erreichbar.\nNeuer Versuch ($retries/3) …"
                errorText.visibility = View.VISIBLE
                handler.postDelayed(retry, 4000)
            } else {
                errorText.text = "${channels[current].name} ist nicht erreichbar.\n" +
                    (if (isTv) "▲▼ anderen Sender wählen" else "Wischen für anderen Sender")
                errorText.visibility = View.VISIBLE
            }
        }
    }

    // ---------------------------------------------------------- Oberfläche

    private fun showInfo() {
        infoNumber.text = (current + 1).toString()
        infoName.text = channels[current].name
        infoBanner.visibility = View.VISIBLE
        handler.removeCallbacks(hideInfo)
        handler.postDelayed(hideInfo, 4000)
    }

    private fun labels(movingIndex: Int = -1): List<String> = channels.mapIndexed { i, c ->
        val mark = if (i == movingIndex) "↕ " else ""
        val live = if (i == current) "  ●" else ""
        "%2d  %s%s%s".format(i + 1, mark, c.name, live)
    }

    private fun refreshList(movingIndex: Int = -1) {
        adapter.clear()
        adapter.addAll(labels(movingIndex))
    }

    private fun showChannelList() {
        infoBanner.visibility = View.GONE
        setMoveMode(false)
        channelPanel.visibility = View.VISIBLE
        channelList.setSelection(current)
        channelList.requestFocus()
    }

    private fun hideChannelList() {
        setMoveMode(false)
        channelPanel.visibility = View.GONE
    }

    private fun setMoveMode(on: Boolean, pos: Int = channelList.selectedItemPosition) {
        if (on && pos !in channels.indices) return
        moveMode = on
        movingPos = if (on) pos else -1
        panelHint.text = when {
            isTv && on -> "▲▼ verschieben   OK ablegen"
            isTv -> "OK einschalten   ▶ verschieben / entfernen"
            on -> "Auf den neuen Platz tippen"
            else -> "Tippen einschalten   lange drücken: verschieben / entfernen"
        }
        refreshList(movingPos)
        // Am TV die Auswahl behalten; am Handy nicht springen
        if (isTv && pos in channels.indices) channelList.setSelection(pos)
    }

    /** Menü für einen Sender: verschieben, entfernen, entfernte wiederherstellen. */
    private fun showActions(pos: Int) {
        if (pos !in channels.indices) return
        val actions = mutableListOf<Pair<String, () -> Unit>>(
            "Verschieben" to { setMoveMode(true, pos) },
            "Aus der Liste entfernen" to { removeChannel(pos) }
        )
        if (hidden.isNotEmpty()) {
            actions += "Entfernte Sender wiederherstellen (${hidden.size})" to { restoreChannels() }
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(channels[pos].name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun removeChannel(pos: Int) {
        if (pos !in channels.indices) return
        if (channels.size <= 1) {
            Toast.makeText(this, "Der letzte Sender bleibt in der Liste", Toast.LENGTH_SHORT).show()
            return
        }
        val gone = channels[pos]
        val wasPlaying = pos == current
        val cur = channels[current]
        val prev = channels[previous]
        channels.removeAt(pos)
        hidden.add(gone.name)
        current = if (wasPlaying) pos.coerceAtMost(channels.lastIndex) else channels.indexOf(cur)
        previous = channels.indexOf(prev).let { if (it < 0) current else it }
        saveState()
        refreshList()
        if (isTv) channelList.setSelection(pos.coerceAtMost(channels.lastIndex))
        if (wasPlaying) tune(current, remember = false)
        Toast.makeText(this, "${gone.name} entfernt – über das Menü wiederherstellbar", Toast.LENGTH_SHORT).show()
    }

    private fun restoreChannels() {
        val back = allChannels.filter { it.name in hidden && it !in channels }
        channels.addAll(back)
        hidden.clear()
        saveState()
        refreshList()
        Toast.makeText(this, "${back.size} Sender wiederhergestellt (am Ende der Liste)", Toast.LENGTH_SHORT).show()
    }

    /** Fernbedienung: aufgenommenen Sender einen Platz nach oben (-1) oder unten (+1) schieben. */
    private fun moveSelected(delta: Int) {
        val from = movingPos
        val to = from + delta
        if (from !in channels.indices || to !in channels.indices) return
        moveItem(from, to)
        movingPos = to
        refreshList(to)
        channelList.setSelection(to)
    }

    /** Sender von Platz [from] nach Platz [to] verschieben, laufenden/letzten Sender mitführen. */
    private fun moveItem(from: Int, to: Int) {
        if (from !in channels.indices || to !in channels.indices || from == to) return
        val cur = channels[current]
        val prev = channels[previous]
        channels.add(to, channels.removeAt(from))
        current = channels.indexOf(cur)
        previous = channels.indexOf(prev)
        saveState()
    }

    private fun addDigit(d: Int) {
        if (digits.length >= 2) digits = ""
        digits += d.toString()
        numberInput.text = digits
        numberInput.visibility = View.VISIBLE
        handler.removeCallbacks(commitNumber)
        // Bei zwei Ziffern oder wenn keine zweite Ziffer mehr sinnvoll ist, sofort umschalten
        val n = digits.toInt()
        if (digits.length == 2 || n * 10 > channels.size) {
            handler.postDelayed(commitNumber, 300)
        } else {
            handler.postDelayed(commitNumber, 1500)
        }
    }

    private fun commitDigits() {
        val n = digits.toIntOrNull() ?: 0
        digits = ""
        numberInput.visibility = View.GONE
        if (n in 1..channels.size) {
            tune(n - 1)
        } else {
            Toast.makeText(this, "Kein Sender auf Platz $n", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------- Fernbedienung

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode

        // Senderliste offen
        if (channelPanel.visibility == View.VISIBLE) {
            val down = event.action == KeyEvent.ACTION_DOWN
            val first = down && event.repeatCount == 0

            // Verschiebe-Modus: ▲▼ schieben den Sender, alles andere legt ihn ab
            if (moveMode) {
                when (code) {
                    KeyEvent.KEYCODE_DPAD_UP -> if (down) moveSelected(-1)
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (down) moveSelected(+1)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK ->
                        if (first) setMoveMode(false)
                }
                return true
            }

            when (code) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU -> {
                    if (first) hideChannelList()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (first) showActions(channelList.selectedItemPosition)
                    return true
                }
            }
            // ListView übernimmt Hoch/Runter/OK
            return super.dispatchKeyEvent(event)
        }

        if (!handlesKey(code)) return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (event.repeatCount > 0) return true   // Gedrückthalten nicht im Dauerfeuer zappen

        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP ->
                tune(current + 1)

            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN ->
                tune(current - 1)

            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_LAST_CHANNEL ->
                tune(previous)

            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_INFO ->
                showInfo()

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (digits.isNotEmpty()) {
                    handler.removeCallbacks(commitNumber); commitDigits()
                } else showChannelList()

            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE ->
                showChannelList()

            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE ->
                player?.let { p ->
                    p.playWhenReady = when (code) {
                        KeyEvent.KEYCODE_MEDIA_PLAY -> true
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> false
                        else -> !p.playWhenReady
                    }
                    // Nach längerer Pause wieder auf "live" springen
                    if (p.playWhenReady) p.seekToDefaultPosition()
                }

            KeyEvent.KEYCODE_BACK -> {
                if (digits.isNotEmpty()) {
                    handler.removeCallbacks(commitNumber)
                    digits = ""
                    numberInput.visibility = View.GONE
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastBackPress < 2000) {
                        finish()
                    } else {
                        lastBackPress = now
                        Toast.makeText(this, "Nochmal Zurück zum Beenden", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            else -> digitOf(code)?.let { addDigit(it) }
        }
        return true
    }

    private fun digitOf(code: Int): Int? = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
        else -> null
    }

    private fun handlesKey(code: Int): Boolean = digitOf(code) != null || code in setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
        KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_LAST_CHANNEL, KeyEvent.KEYCODE_INFO,
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_BACK
    )
}
