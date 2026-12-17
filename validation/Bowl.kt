import com.tibetsound.lab.dsp.*
import kotlin.math.*
import java.util.Random
const val SR = 44100
fun bowl(f0: Double, rt60: Double, durSec: Int, noiseDb: Double, seed: Long, beatHz: Double = 1.6,
         partials: List<Triple<Double, Double, Double>> = listOf(Triple(2.7, -14.0, 0.5), Triple(5.1, -22.0, 0.3)),
         peak: Double = 0.5): FloatArray {
    val n = SR * durSec
    val out = FloatArray(n)
    val rnd = Random(seed)
    val noiseAmp = 10.0.pow(noiseDb / 20.0)
    val ph0 = rnd.nextDouble() * 6.28
    val ph1 = rnd.nextDouble() * 6.28
    // inizio con 0.15 s di quasi-silenzio prima del colpo (realistico)
    val onset = (0.15 * SR).toInt()
    for (i in 0 until n) {
        val t = (i - onset).toDouble() / SR
        var s = 0.0
        if (t >= 0) {
            val env = exp(-6.9078 * t / rt60) * (1.0 - exp(-t / 0.004)) // attacco 4 ms
            s += env * (sin(2 * PI * f0 * t + ph0) + 0.7 * sin(2 * PI * (f0 + beatHz) * t + ph1))
            for ((ratio, db, rtFactor) in partials) {
                val a = 10.0.pow(db / 20.0)
                val e2 = exp(-6.9078 * t / (rt60 * rtFactor))
                s += a * e2 * sin(2 * PI * f0 * ratio * t + ph0 * ratio)
            }
        }
        out[i] = (s * peak / 1.7 + rnd.nextGaussian() * noiseAmp).toFloat()
    }
    return out
}
