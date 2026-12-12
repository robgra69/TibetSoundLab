package com.tibetsound.lab.data.local

import androidx.room.*
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class BowlUsageCategory(val label: String) {
    COLLECTION("Collezione Privata"),
    SOUND_HEALING("Sound Healing / Terapia"),
    INVENTORY("Magazzino / Vendita")
}

@Serializable
@Entity(tableName = "singing_bowls")
data class SingingBowlEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogCode: String,
    val name: String,
    val createdAtTimestamp: Long,
    val diameterMm: Double,
    val heightMm: Double,
    val weightGrams: Double,
    val rimThicknessMm: Double,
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

class BowlTypeConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromStringList(list: List<String>): String = json.encodeToString(list)

    @TypeConverter
    fun toStringList(raw: String): List<String> = json.decodeFromString(raw)

    @TypeConverter
    fun fromAcoustic(res: AcousticAnalysisResult?): String? = res?.let { json.encodeToString(it) }

    @TypeConverter
    fun toAcoustic(raw: String?): AcousticAnalysisResult? = raw?.let { json.decodeFromString(it) }

    @TypeConverter
    fun fromQuality(rep: QualityReport): String = json.encodeToString(rep)

    @TypeConverter
    fun toQuality(raw: String): QualityReport = json.decodeFromString(raw)
}
