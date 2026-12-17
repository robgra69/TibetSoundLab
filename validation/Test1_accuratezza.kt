import com.tibetsound.lab.dsp.*
import com.tibetsound.lab.domain.scoring.*
import kotlin.math.*
import java.util.Random

fun main() {
    val eng = AudioAnalyzerEngine()
    println("=== A) Accuratezza RT60 (verità nota), rumore -70 dBFS, 60 s ===")
    println("verità_RT60  T20   T30   RT60  EDT   | f0   stab  HNR  beat  Q")
    for (rt in listOf(6.0, 12.0, 20.0, 30.0, 45.0)) {
        val sig = bowl(220.0, rt, 60, -70.0, 1)
        val r = eng.analyzeSignal(sig, "x.wav")
        println(String.format("%6.1f      %5.1f %5.1f %5.1f %5.1f | %6.2f %4.1f %5.1f %4.2f/%3.0f%%",
            rt, r.sustainT20Sec, r.sustainT30Sec, r.sustainRt60Sec, r.schroederEdtSec, r.fundamentalHz,
            r.fundamentalStabilityCents, r.harmonicToNoiseRatioDb, r.beatFrequencyHz, r.beatModulationDepthPercent))
    }
    println("\n=== B) Effetto del rumore di fondo su RT60=30 s ===")
    for (nz in listOf(-80.0, -70.0, -60.0, -50.0, -40.0)) {
        val r = eng.analyzeSignal(bowl(220.0, 30.0, 60, nz, 2), "x.wav")
        println(String.format("rumore %5.0f dB: T20=%5.1f T30=%5.1f RT60=%5.1f EDT=%5.1f HNR=%5.1f warn=%s",
            nz, r.sustainT20Sec, r.sustainT30Sec, r.sustainRt60Sec, r.schroederEdtSec, r.harmonicToNoiseRatioDb, r.analysisWarnings.size))
    }
    println("\n=== C) Frequenza e cents (verità nota) ===")
    for (f in listOf(432.0, 440.0, 220.0, 108.0, 174.6, 1000.0)) {
        val r = eng.analyzeSignal(bowl(f, 25.0, 40, -70.0, 3, beatHz = 0.0), "x.wav")
        val (n432, c432) = AudioAnalyzerEngine.frequencyToNoteAndCents(f, 432.0)
        println(String.format("f0 vero %7.2f -> misurata %8.3f (errore %+.3f cents) | nota432 %s %+.1f c (attesa %s %+.1f)",
            f, r.fundamentalHz, 1200 * ln(r.fundamentalHz / f) / ln(2.0), r.noteName432, r.centsDeviation432, n432, c432))
    }
    println("\n=== D) Battimento (verità nota) ===")
    for (b in listOf(0.0, 0.5, 1.0, 2.0, 4.0, 7.0)) {
        val r = eng.analyzeSignal(bowl(220.0, 30.0, 60, -70.0, 4, beatHz = b), "x.wav")
        println(String.format("battimento vero %.1f Hz -> misurato %.2f Hz, profondità %.0f%%, coerenza %.2f", b, r.beatFrequencyHz, r.beatModulationDepthPercent, r.beatPhaseCoherence))
    }
    println("\n=== E) Ripetibilità: 12 repliche (stessa campana, rumore diverso), RT60=30 ===")
    val vals = HashMap<String, MutableList<Double>>()
    for (seed in 1L..12L) {
        val sig = bowl(220.0, 30.0, 60, -62.0, 100 + seed)
        val r = eng.analyzeSignal(sig, "x.wav")
        for (st in EvaluationStrictness.values()) {
            val q = QualityScorer.evaluate(r, 210.0, 1100.0, CraftsmanshipType.HAND_HAMMERED, AlloyType.SEVEN_METALS_BRONZE, 95.0, 3.5, st, 60.0)
            vals.getOrPut("score_" + st.name) { ArrayList() }.add(q.totalScore.toDouble())
        }
        vals.getOrPut("T20") { ArrayList() }.add(r.sustainT20Sec)
        vals.getOrPut("RT60") { ArrayList() }.add(r.sustainRt60Sec)
        vals.getOrPut("EDT") { ArrayList() }.add(r.schroederEdtSec)
        vals.getOrPut("HNR") { ArrayList() }.add(r.harmonicToNoiseRatioDb)
        vals.getOrPut("stab") { ArrayList() }.add(r.fundamentalStabilityCents)
        vals.getOrPut("consonanza") { ArrayList() }.add(r.modalConsonanceIndex)
        vals.getOrPut("inarm") { ArrayList() }.add(r.inharmonicityIndex)
        vals.getOrPut("centroide") { ArrayList() }.add(r.spectralCentroidHz)
    }
    for ((k, v) in vals) {
        val m = v.average(); val sd = sqrt(v.map { (it - m).pow(2) }.average())
        println(String.format("%-18s media %8.2f  dev.std %6.2f  (CV %.1f%%)  min %.1f max %.1f", k, m, sd, if (m != 0.0) 100 * sd / abs(m) else 0.0, v.min(), v.max()))
    }
}
