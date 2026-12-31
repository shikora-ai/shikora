package app.shikora.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Process
import app.shikora.core.DebugLog
import kotlin.concurrent.thread

/**
 * Microphone and speaker for a live conversation: 16-bit mono PCM both ways.
 *
 * Runs in "communication" mode so the phone cancels its own speaker from the microphone;
 * without that the assistant would hear itself and stop talking.
 */
class AudioIO(context: Context, private val listener: Listener) {
    /** Called on audio threads. */
    interface Listener {
        fun onMicAudio(pcm: ByteArray)
        fun onPlayingChanged(playing: Boolean)
        fun onAudioLost()
    }

    private class Chunk(val pcm: ByteArray, var offset: Int = 0)

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(VOICE_ATTRIBUTES)
        .setOnAudioFocusChangeListener { change ->
            // Another app (usually a phone call) took over the audio.
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                listener.onAudioLost()
            }
        }
        .build()

    @Volatile
    private var running = false
    private var record: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var track: AudioTrack? = null
    private var threads = emptyList<Thread>()

    // Guarded by playbackLock.
    private val playbackLock = Any()
    private val queue = ArrayDeque<Chunk>()
    private val ledger = PlaybackLedger(SAMPLE_RATE)
    private val interruptedItems = mutableSetOf<String>()

    /** Returns false when the microphone or speaker cannot be opened. */
    fun start(): Boolean {
        if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (audioManager.requestAudioFocus(focusRequest) !=
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        ) {
            return false
        }
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        routeOutput()

        val newRecord: AudioRecord
        val newTrack: AudioTrack
        try {
            newRecord = openMicrophone().also { record = it }
            newTrack = openSpeaker().also { track = it }
            newRecord.startRecording()
            newTrack.play()
        } catch (e: RuntimeException) {
            DebugLog.log("Audio could not start: ${e.javaClass.simpleName}")
            stop()
            return false
        }
        if (newRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            stop()
            return false
        }

        running = true
        threads = listOf(
            thread(name = "shikora-mic") { captureLoop(newRecord) },
            thread(name = "shikora-speaker") { playbackLoop(newTrack) },
        )
        return true
    }

    fun play(itemId: String, contentIndex: Int, pcm: ByteArray) {
        synchronized(playbackLock) {
            // Audio already on its way when the user interrupted must not be heard.
            if (itemId in interruptedItems) return
            queue += Chunk(pcm)
            ledger.add(itemId, contentIndex, pcm.size / BYTES_PER_FRAME)
        }
    }

    /** Silences the assistant now and reports how much of each message was heard. */
    fun interrupt(): List<HeardAudio> = synchronized(playbackLock) {
        val track = track ?: return emptyList()
        val cut = ledger.interrupt(track.playedFrames())
        interruptedItems += cut.map { it.itemId }
        queue.clear()
        // flush() also resets the playback position to zero, matching the ledger.
        track.pause()
        track.flush()
        track.play()
        cut
    }

    /** Must not be called from the audio threads. */
    fun stop() {
        running = false
        threads.forEach { it.join(THREAD_STOP_TIMEOUT_MS) }
        threads = emptyList()
        echoCanceler?.release()
        echoCanceler = null
        record?.release()
        record = null
        synchronized(playbackLock) {
            track?.release()
            track = null
            queue.clear()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }
        audioManager.mode = AudioManager.MODE_NORMAL
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun captureLoop(record: AudioRecord) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val buffer = ByteArray(MIC_CHUNK_BYTES)
        while (running) {
            val read = record.read(buffer, 0, buffer.size)
            if (read < 0) {
                DebugLog.log("Microphone read failed: $read")
                if (running) listener.onAudioLost()
                return
            }
            if (read > 0) listener.onMicAudio(buffer.copyOf(read))
        }
    }

    private fun playbackLoop(track: AudioTrack) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var wasPlaying = false
        while (running) {
            var written = 0
            val playing = synchronized(playbackLock) {
                queue.firstOrNull()?.let { chunk ->
                    // Non-blocking, so interrupt() never has to wait for the speaker.
                    written = track.write(
                        chunk.pcm,
                        chunk.offset,
                        chunk.pcm.size - chunk.offset,
                        AudioTrack.WRITE_NON_BLOCKING,
                    )
                    if (written > 0) chunk.offset += written
                    if (chunk.offset >= chunk.pcm.size) queue.removeFirst()
                }
                !ledger.isFinished(track.playedFrames())
            }
            if (written < 0) {
                DebugLog.log("Speaker write failed: $written")
                if (running) listener.onAudioLost()
                return
            }
            if (playing != wasPlaying) {
                wasPlaying = playing
                listener.onPlayingChanged(playing)
            }
            if (written == 0) Thread.sleep(PLAYBACK_POLL_MS)
        }
    }

    // start() checks the permission before calling this.
    @SuppressLint("MissingPermission")
    private fun openMicrophone(): AudioRecord {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, MIC_CHUNK_BYTES * 4),
        )
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)
                ?.apply { enabled = true }
        }
        DebugLog.log("Echo canceler on: ${echoCanceler?.enabled == true}")
        return record
    }

    private fun openSpeaker(): AudioTrack {
        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        return AudioTrack.Builder()
            .setAudioAttributes(VOICE_ATTRIBUTES)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuffer, SPEAKER_BUFFER_BYTES))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** Communication mode defaults to the earpiece; use the loudspeaker unless wired up. */
    private fun routeOutput() {
        val wiredHeadset = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { it.type in WIRED_HEADSETS }
        if (wiredHeadset) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let(audioManager::setCommunicationDevice)
        } else {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = true
        }
    }

    private fun AudioTrack.playedFrames(): Long = playbackHeadPosition.toLong() and 0xFFFFFFFFL

    companion object {
        /** What the OpenAI Realtime API uses in both directions. */
        const val SAMPLE_RATE = 24_000
        private const val BYTES_PER_FRAME = 2
        private const val MIC_CHUNK_BYTES = SAMPLE_RATE * BYTES_PER_FRAME / 25 // 40 ms
        private const val SPEAKER_BUFFER_BYTES = SAMPLE_RATE * BYTES_PER_FRAME / 5 // 200 ms
        private const val PLAYBACK_POLL_MS = 10L
        private const val THREAD_STOP_TIMEOUT_MS = 500L

        private val WIRED_HEADSETS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )

        private val VOICE_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
