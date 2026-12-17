import com.tibetsound.lab.dsp.*
import com.tibetsound.lab.domain.scoring.*
import kotlin.math.*
import java.util.Random

fun sc(r: AcousticAnalysisResult) = EvaluationStrictness.values().joinToString(" ") {
    it.shortLabel + "=" + QualityScorer.evaluate(r, 210.0, 1100.0, CraftsmanshipType.HAND_HAMMERED, AlloyType.SEVEN_METALS_BRONZE, 95.0, 3.5, it, 60.0).totalScore }

fun main() {
    val eng = AudioAnalyzerEngine()
    fun line(name: String, sig: FloatArray) {
        try {
            val r = eng.analyzeSignal(sig, "x.wav")
            println(String.format("%-30s f0=%7.2f stab=%5.2f T20=%5.1f RT60=%5.1f EDT=%5.1f HNR=%4.1f flat=%.3f buzz=%-5s warn=%d | %s",
                name, r.fundamentalHz, r.fundamentalStabilityCents, r.sustainT20Sec, r.sustainRt60Sec, r.schroederEdtSec, r.harmonicToNoiseRatioDb, r.spectralFlatness, r.hasMetallicBuzzOrCrack, r.analysisWarnings.size, sc(r)))
        } catch (e: Exception) { println(String.format("%-30s ERRORE: %s", name, e.message)) }
    }
    println("--- F) Invarianza al livello di registrazione (RT60 30, rumore assoluto -70 dBFS) ---")
    for (pk in listOf(0.9, 0.5, 0.2, 0.05, 0.01)) line("picco %.2f".format(pk), bowl(220.0, 30.0, 60, -70.0, 7, peak = pk))
    println("--- G) Durata registrazione (RT60 vero 30 s e 60 s) ---")
    for (d in listOf(15, 20, 30, 45, 60, 90)) { line("RT60=30 dur=${d}s", bowl(220.0, 30.0, d, -70.0, 8)); line("RT60=60 dur=${d}s", bowl(220.0, 60.0, d, -70.0, 8)) }
    println("--- H) Frequenze estreme ---")
    for (f in listOf(65.0, 80.0, 110.0, 330.0, 660.0, 1200.0)) line("f0=$f", bowl(f, 25.0, 40, -70.0, 9))
    println("--- I) Rilevazione rumori metallici (rattle / crepa) ---")
    val base = bowl(220.0, 30.0, 60, -70.0, 10)
    fun withRattle(db: Double, mod: Double): FloatArray { val rnd = Random(5); val a = 10.0.pow(db / 20.0); val o = base.copyOf()
        for (i in o.indices) { val t = i.toDouble() / SR; val env = exp(-6.9078 * max(0.0, t - 0.15) / 30.0); val m = 0.5 * (1 + sin(2 * PI * mod * t))
            o[i] = (o[i] + (a * env * m * (sin(2 * PI * 3300 * t) + 0.6 * sin(2 * PI * 4700 * t + 1) + 0.5 * rnd.nextGaussian())).toFloat()) }; return o }
    line("pulita", base)
    for (db in listOf(-50.0, -40.0, -30.0, -20.0)) line("rattle %.0f dB (mod 11 Hz)".format(db), withRattle(db, 11.0))
    // saturazione
    val clip = FloatArray(base.size) { (base[it] * 6f).coerceIn(-1f, 1f) }
    line("saturata (x6, clip)", clip)
    println("--- L) Segnali degeneri ---")
    line("silenzio", FloatArray(SR * 20))
    val rnd = Random(3); line("solo rumore -45 dB", FloatArray(SR * 20) { (rnd.nextGaussian() * 10.0.pow(-45.0 / 20)).toFloat() })
    line("offset DC 0.2 + campana", FloatArray(base.size) { base[it] + 0.2f })
    println("--- M) Deriva intonativa vera (3 cents in 40 s) ---")
    val n = SR * 50; val d = FloatArray(n); var ph = 0.0; for (i in 0 until n) { val t = i.toDouble() / SR; val f = 220.0 * 2.0.pow((-3.0 * min(t, 40.0) / 40.0) / 1200.0); ph += 2 * PI * f / SR; d[i] = (0.4 * exp(-6.9078 * t / 40.0) * sin(ph)).toFloat() }
    line("deriva -3 cents/40 s", d)
    val d2 = FloatArray(n); ph = 0.0; for (i in 0 until n) { val t = i.toDouble() / SR; val f = 220.0 * 2.0.pow((-12.0 * min(t, 40.0) / 40.0) / 1200.0); ph += 2 * PI * f / SR; d2[i] = (0.4 * exp(-6.9078 * t / 40.0) * sin(ph)).toFloat() }
    line("deriva -12 cents/40 s", d2)
}
