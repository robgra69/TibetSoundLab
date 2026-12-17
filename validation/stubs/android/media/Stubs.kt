package android.media
class AudioFormat { companion object { const val CHANNEL_IN_MONO = 16; const val ENCODING_PCM_16BIT = 2 } }
class AudioRecord(src: Int, rate: Int, ch: Int, enc: Int, buf: Int) {
    companion object { const val STATE_INITIALIZED = 1; const val RECORDSTATE_RECORDING = 3
        fun getMinBufferSize(a: Int, b: Int, c: Int) = 4096 }
    val state = 1; val recordingState = 3
    fun startRecording() {}; fun stop() {}; fun release() {}
    fun read(a: ShortArray, o: Int, l: Int) = 0
}
class MediaRecorder { object AudioSource { const val MIC = 1; const val UNPROCESSED = 9 } }
