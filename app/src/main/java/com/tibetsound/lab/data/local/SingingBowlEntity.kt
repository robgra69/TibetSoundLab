package com.tibetsound.lab.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class BowlUsageCategory(val label: String) {
    SOUND_HEALING("Sound Healing / Terapia"),
    MEDITATION("Meditazione / Mindfulness"),
    COLLECTION("Collezione / Antiquariato"),
    CONCERT("Uso Concertistico / Bagno Sonoro")
}

@Serializable
enum class BowlTypology(val label: String, val acousticTrait: String) {
    JAMBATI("Jambati", "Fondo piatto e pareti alte: suono profondo, ricco di sub-armonici e lungo sustain."),
    THADOBATI("Thadobati", "Pareti verticali e fondo piatto: timbro equilibrato, fondamentale netta e grande versatilità."),
    MANI("Mani", "Pareti spesse e bordo rientrante: acuta, squillante e grande proiezione nello sfregamento."),
    JHUMKA("Jhumka", "Profilo svasato e lavorazione finissima: armonici cristallini e rapida risposta."),
    MANIPURI("Manipuri", "Bassa e svasata con bordo sottile: brillante, luminosa e ricchissima di sovratoni."),
    RIMUNA("Rimuna", "Pareti robuste e profilo raccolto: suono caldo, avvolgente e ottima tenuta modale."),
    LINGAM("Lingam", "Cono centrale sul fondo: risonanza focalizzata, alta stabilità e canto continuo."),
    NAGA("Naga", "Con piedistallo integrato: timbro complesso con battimenti modulati molto espressivi."),
    ULTABATI("Ultabati", "Bordo incurvato verso l'interno: grande riserva di energia nelle frequenze gravi."),
    GOALBATI("Goalbati", "Forma semisferica arrotondata: morbida, calda e priva di spigoli armonici."),
    ALTRO("Altro", "Profilo artigianale speciale o ibrido.")
}

@Serializable
enum class BowlAgeCategory(val label: String) {
    ANTICA("Antica"),
    NUOVA("Nuova")
}

@Serializable
@Entity(tableName = "singing_bowls")
data class SingingBowlEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val catalogCode: String,
    val name: String,
    val createdAtTimestamp: Long,
    val diameterMm: Double,
    val heightMm: Double,
    val weightGrams: Double,
    val rimThicknessMm: Double,
    val bowlTypology: BowlTypology = BowlTypology.THADOBATI,
    val ageCategory: BowlAgeCategory = BowlAgeCategory.NUOVA,
    val alloyType: AlloyType,
    val craftsmanshipType: CraftsmanshipType,
    val originRegion: String,
    val estimatedEra: String,
    val purchasePriceEur: Double,
    val estimatedValueEur: Double,
    val conditionNotes: String,
    val usageCategory: BowlUsageCategory,
    val photoPaths: List<String>,
    val percussionWavPath: String?,
    val rimmingWavPath: String?,
    val percussionAnalysis: AcousticAnalysisResult?,
    val rimmingAnalysis: AcousticAnalysisResult?,
    val qualityReport: QualityReport,
    val totalQualityScore: Int
)

@Serializable
@Entity(tableName = "saved_harmonic_sets")
data class SavedHarmonicSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val setCode: String,
    val name: String,
    val createdAtTimestamp: Long,
    val archetypeLabel: String,
    val setCharacterName: String,
    val compatibilityVerdictLabel: String,
    val overallSetHarmonyScore: Int,
    val averagePairConsonance: Double,
    val tuningPreference: String,
    val bowlIds: List<Long>,
    val bowlCodes: List<String>,
    val designResult: HarmonicSetDesignResult,
    val customFunctionNotes: String = "",
    val sessionDurationMinutes: Int = 45
)

class BowlTypeConverters {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @TypeConverter
    fun fromStringList(list: List<String>): String = json.encodeToString(list)

    @TypeConverter
    fun toStringList(raw: String): List<String> =
        if (raw.isBlank()) emptyList() else json.decodeFromString(raw)

    @TypeConverter
    fun fromLongList(list: List<Long>): String = json.encodeToString(list)

    @TypeConverter
    fun toLongList(raw: String): List<Long> =
        if (raw.isBlank()) emptyList() else json.decodeFromString(raw)

    @TypeConverter
    fun fromHarmonicSetDesignResult(res: HarmonicSetDesignResult): String = json.encodeToString(res)

    @TypeConverter
    fun toHarmonicSetDesignResult(raw: String): HarmonicSetDesignResult = json.decodeFromString(raw)

    @TypeConverter
    fun fromAcousticResult(res: AcousticAnalysisResult?): String =
        res?.let { json.encodeToString(it) } ?: ""

    @TypeConverter
    fun toAcousticResult(raw: String): AcousticAnalysisResult? =
        if (raw.isBlank()) null else json.decodeFromString(raw)

    @TypeConverter
    fun fromQualityReport(report: QualityReport): String = json.encodeToString(report)

    @TypeConverter
    fun toQualityReport(raw: String): QualityReport = json.decodeFromString(raw)

    @TypeConverter
    fun fromAlloy(v: AlloyType): String = v.name

    @TypeConverter
    fun toAlloy(raw: String): AlloyType =
        runCatching { AlloyType.valueOf(raw) }.getOrDefault(AlloyType.OTHER)

    @TypeConverter
    fun fromCraftsmanship(v: CraftsmanshipType): String = v.name

    @TypeConverter
    fun toCraftsmanship(raw: String): CraftsmanshipType =
        runCatching { CraftsmanshipType.valueOf(raw) }.getOrDefault(CraftsmanshipType.HAND_HAMMERED)

    @TypeConverter
    fun fromCategory(v: BowlUsageCategory): String = v.name

    @TypeConverter
    fun toCategory(raw: String): BowlUsageCategory =
        runCatching { BowlUsageCategory.valueOf(raw) }.getOrDefault(BowlUsageCategory.SOUND_HEALING)

    @TypeConverter
    fun fromTypology(v: BowlTypology): String = v.name

    @TypeConverter
    fun toTypology(raw: String): BowlTypology =
        runCatching { BowlTypology.valueOf(raw) }.getOrDefault(BowlTypology.THADOBATI)

    @TypeConverter
    fun fromAgeCategory(v: BowlAgeCategory): String = v.name

    @TypeConverter
    fun toAgeCategory(raw: String): BowlAgeCategory =
        runCatching { BowlAgeCategory.valueOf(raw) }.getOrDefault(BowlAgeCategory.NUOVA)
}
