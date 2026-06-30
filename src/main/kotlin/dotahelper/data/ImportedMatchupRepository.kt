package dotahelper.data

import com.google.gson.Gson
import dotahelper.model.HeroMetaStats
import dotahelper.model.MatchupSource
import dotahelper.model.MatchupStat
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists

class ImportedMatchupRepository private constructor(
    val source: MatchupSource,
    val generatedAt: String?,
    val metaStats: Map<Int, HeroMetaStats>,
    private val matchups: Map<Pair<Int, Int>, MatchupStat>,
) {
    val size: Int
        get() = matchups.size

    val isEmpty: Boolean
        get() = matchups.isEmpty()

    fun find(candidateHeroId: Int, enemyHeroId: Int): MatchupStat? =
        matchups[candidateHeroId to enemyHeroId]

    fun hasAnyFor(candidateHeroIds: Set<Int>, enemyHeroIds: Set<Int>): Boolean =
        candidateHeroIds.any { candidateId ->
            enemyHeroIds.any { enemyId -> matchups.containsKey(candidateId to enemyId) }
        }

    companion object {
        private val gson = Gson()

        fun empty(source: MatchupSource): ImportedMatchupRepository =
            ImportedMatchupRepository(source, null, emptyMap(), emptyMap())

        fun loadDefault(source: MatchupSource): ImportedMatchupRepository {
            val locations = locationsFor(source)
            locations.localPaths.forEach { path ->
                if (path.exists()) {
                    runCatching { load(path, source) }
                        .getOrNull()
                        ?.takeUnless { it.isEmpty }
                        ?.let { return it }
                }
            }

            locations.resourcePaths.forEach { resourcePath ->
                val stream = ImportedMatchupRepository::class.java.getResourceAsStream(resourcePath)
                    ?: return@forEach
                runCatching {
                    InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                        fromDto(gson.fromJson(reader, ImportFileDto::class.java), source)
                    }
                }.getOrNull()
                    ?.takeUnless { it.isEmpty }
                    ?.let { return it }
            }
            return empty(source)
        }

        fun load(path: Path, expectedSource: MatchupSource): ImportedMatchupRepository =
            Files.newBufferedReader(path, StandardCharsets.UTF_8).use { reader ->
                fromDto(gson.fromJson(reader, ImportFileDto::class.java), expectedSource)
            }

        private fun fromDto(dto: ImportFileDto?, expectedSource: MatchupSource): ImportedMatchupRepository {
            requireNotNull(dto) { "Matchup dataset is empty" }
            val declaredSource = dto.source?.toMatchupSource()
            require(declaredSource == null || declaredSource == expectedSource) {
                "Expected ${expectedSource.name} dataset, found ${dto.source}"
            }

            val metaStats = dto.heroMeta.associate { row ->
                row.heroId to HeroMetaStats(
                    heroId = row.heroId,
                    gamesPlayed = row.gamesPlayed,
                    wins = row.wins,
                )
            }
            val records = dto.records.mapNotNull { record ->
                if (record.candidateHeroId <= 0 || record.enemyHeroId <= 0) return@mapNotNull null
                val stat = MatchupStat(
                    candidateHeroId = record.candidateHeroId,
                    enemyHeroId = record.enemyHeroId,
                    gamesPlayed = record.gamesPlayed ?: 0,
                    candidateWins = record.candidateWins,
                    advantagePp = record.advantagePp,
                )
                (record.candidateHeroId to record.enemyHeroId) to stat
            }.toMap()
            return ImportedMatchupRepository(
                source = expectedSource,
                generatedAt = dto.generatedAt,
                metaStats = metaStats,
                matchups = records,
            )
        }

        private fun locationsFor(source: MatchupSource): DatasetLocations =
            when (source) {
                MatchupSource.Dotabuff -> DatasetLocations(
                    localPaths = listOf(
                        Path.of("data", "dotabuff_matchups.json"),
                        Path.of("data", "import_matchups.json"),
                        Path.of("dotabuff_matchups.json"),
                        Path.of("import_matchups.json"),
                    ),
                    resourcePaths = listOf(
                        "/data/dotabuff_matchups.json",
                        "/data/import_matchups.json",
                        "/data/import_matchups.example.json",
                    ),
                )

                MatchupSource.OpenDota -> DatasetLocations(
                    localPaths = listOf(
                        Path.of("data", "opendota_matchups.json"),
                        Path.of("opendota_matchups.json"),
                    ),
                    resourcePaths = listOf("/data/opendota_matchups.json"),
                )
            }

        private fun String.toMatchupSource(): MatchupSource? =
            when (lowercase()) {
                "dotabuff" -> MatchupSource.Dotabuff
                "opendota" -> MatchupSource.OpenDota
                else -> null
            }
    }

    private data class DatasetLocations(
        val localPaths: List<Path>,
        val resourcePaths: List<String>,
    )

    private data class ImportFileDto(
        val schemaVersion: Int? = null,
        val source: String? = null,
        val generatedAt: String? = null,
        val heroMeta: List<HeroMetaDto> = emptyList(),
        val records: List<ImportRecordDto> = emptyList(),
    )

    private data class HeroMetaDto(
        val heroId: Int,
        val gamesPlayed: Int,
        val wins: Int,
    )

    private data class ImportRecordDto(
        val candidateHeroId: Int,
        val enemyHeroId: Int,
        val advantagePp: Double? = null,
        val candidateWinrateVsEnemy: Double? = null,
        val gamesPlayed: Int? = null,
        val candidateWins: Int? = null,
    )
}
