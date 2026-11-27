package de.oerlive.tv

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import org.json.JSONArray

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
 */
class MainActivity : Activity() {

    private lateinit var channels: List<Channel>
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

        channels = loadChannels()
        current = prefs.getInt("current", 0).coerceIn(0, channels.lastIndex)
        previous = prefs.getInt("previous", current).coerceIn(0, channels.lastIndex)

        channelList.adapter = ArrayAdapter(
            this, R.layout.item_channel, android.R.id.text1,
            channels.mapIndexed { i, c -> "%2d  %s".format(i + 1, c.name) }
        )
        channelList.onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
            hideChannelList()
            tune(pos)
        }
    }

    override fun onStart() {
        super.onStart()
        val p = ExoPlayer.Builder(this).build()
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

    private fun tune(index: Int, remember: Boolean = true) {
        if (channels.isEmpty()) return
        val target = ((index % channels.size) + channels.size) % channels.size
        if (remember && target != current) previous = current
        current = target
        retries = 0
        prefs.edit().putInt("current", current).putInt("previous", previous).apply()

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
                errorText.text = "${channels[current].name} ist nicht erreichbar.\n▲▼ anderen Sender wählen"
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

    private fun showChannelList() {
        infoBanner.visibility = View.GONE
        channelPanel.visibility = View.VISIBLE
        channelList.setItemChecked(current, true)
        channelList.setSelection(current)
        channelList.requestFocus()
    }

    private fun hideChannelList() {
        channelPanel.visibility = View.GONE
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

        // Senderliste offen: ListView übernimmt Hoch/Runter/OK, wir nur Zurück/Links
        if (channelPanel.visibility == View.VISIBLE) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_LEFT ||
                code == KeyEvent.KEYCODE_MENU
            ) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) hideChannelList()
                return true
            }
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
