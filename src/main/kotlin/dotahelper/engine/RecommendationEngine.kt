package dotahelper.engine

import dotahelper.data.ImportedMatchupRepository
import dotahelper.model.EnemyPickSlot
import dotahelper.model.Hero
import dotahelper.model.HeroMetaStats
import dotahelper.model.MatchupSource
import dotahelper.model.MatchupStat
import dotahelper.model.PerEnemyMatchup
import dotahelper.model.PlayerRole
import dotahelper.model.RecommendationRequest
import dotahelper.model.RecommendationResult
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sqrt

class RecommendationService(
    private val heroes: List<Hero>,
    private val datasets: Map<MatchupSource, ImportedMatchupRepository>,
) {
    val availableSources: List<MatchupSource> = MatchupSource.entries
        .filter { source -> datasets[source]?.isEmpty == false }

    fun recommend(request: RecommendationRequest): List<RecommendationResult> {
        val visibleEnemies = request.enemyPick.mapNotNull { it.hero }
        if (visibleEnemies.isEmpty()) return emptyList()

        val candidateIds = heroes
            .asSequence()
            .filter { candidate -> request.playerRole?.let { it in candidate.positions } ?: true }
            .filter { candidate -> request.candidateHeroIds?.contains(candidate.id) ?: true }
            .filter { candidate -> visibleEnemies.none { it.id == candidate.id } }
            .map { it.id }
            .toSet()

        if (candidateIds.isEmpty()) return emptyList()

        val dataset = datasets[request.matchupSource]
            ?.takeUnless { it.isEmpty }
            ?: error("Локальные данные ${request.matchupSource.label} не найдены")
        return RecommendationEngine.recommend(
            heroes = heroes,
            metaStats = dataset.metaStats,
            request = request,
            matchupFor = dataset::find,
        )
    }
}

object RecommendationEngine {
    fun recommend(
        heroes: List<Hero>,
        metaStats: Map<Int, HeroMetaStats>,
        request: RecommendationRequest,
        matchupFor: (candidateHeroId: Int, enemyHeroId: Int) -> MatchupStat?,
    ): List<RecommendationResult> {
        val visibleEnemySlots = request.enemyPick.filter { it.hero != null }
        if (visibleEnemySlots.isEmpty()) return emptyList()

        val enemies = visibleEnemySlots.mapNotNull { it.hero }
        val maxGames = metaStats.values.maxOfOrNull { it.gamesPlayed }?.takeIf { it > 0 } ?: 1

        val ranked = heroes
            .asSequence()
            .filter { candidate -> request.playerRole?.let { it in candidate.positions } ?: true }
            .filter { candidate -> request.candidateHeroIds?.contains(candidate.id) ?: true }
            .filter { candidate -> enemies.none { it.id == candidate.id } }
            .mapNotNull { candidate ->
                val candidateMeta = metaStats[candidate.id] ?: HeroMetaStats(candidate.id, 0, 0)
                val perEnemy = request.enemyPick.map { slot ->
                    val enemyHero = slot.hero
                    val advantage = enemyHero?.let { enemy ->
                        val matchup = matchupFor(candidate.id, enemy.id)
                        matchup?.advantagePp ?: matchup?.winRate?.let { (it - candidateMeta.winRate) * 100.0 }
                    }
                    PerEnemyMatchup(
                        enemySlotRole = slot.role,
                        enemyHero = enemyHero,
                        advantagePp = advantage,
                    )
                }

                val available = perEnemy.filter { it.enemyHero != null && it.advantagePp != null }
                if (available.isEmpty()) return@mapNotNull null

                val weightedAdvantage = available.weightedAverage { matchup ->
                    val stat = matchup.enemyHero?.let { enemy -> matchupFor(candidate.id, enemy.id) }
                    sampleWeight(stat?.gamesPlayed ?: 0)
                }
                val metaScore = ((candidateMeta.winRate - 0.5) * 100.0).coerceIn(-10.0, 10.0)
                val popularityScore = popularityScore(candidateMeta.gamesPlayed, maxGames)
                val coverage = available.size.toDouble() / visibleEnemySlots.size.toDouble()
                val finalScore = 0.80 * weightedAdvantage + 0.15 * metaScore + 0.05 * popularityScore

                RecommendationResult(
                    rank = 0,
                    hero = candidate,
                    teamCounterCoefficient = weightedAdvantage,
                    perEnemyMatchups = perEnemy,
                    finalScore = finalScore,
                    dataCoverage = coverage,
                )
            }
            .sortedWith(compareByDescending<RecommendationResult> { it.finalScore }.thenBy { it.hero.name })
            .take(request.limit)
            .toList()

        return ranked.mapIndexed { index, result -> result.copy(rank = index + 1) }
    }

    private fun List<PerEnemyMatchup>.weightedAverage(weightFor: (PerEnemyMatchup) -> Double): Double {
        val weighted = map { matchup ->
            val weight = weightFor(matchup)
            val value = matchup.advantagePp ?: 0.0
            value * weight to weight
        }
        val totalWeight = weighted.sumOf { it.second }.takeIf { it > 0.0 } ?: 1.0
        return weighted.sumOf { it.first } / totalWeight
    }

    private fun sampleWeight(gamesPlayed: Int): Double =
        min(1.0, sqrt(gamesPlayed.coerceAtLeast(0).toDouble()) / sqrt(5000.0))
            .coerceAtLeast(0.15)

    private fun popularityScore(gamesPlayed: Int, maxGames: Int): Double {
        if (gamesPlayed <= 0 || maxGames <= 0) return 0.0
        return (ln(gamesPlayed.toDouble() + 1.0) / ln(maxGames.toDouble() + 1.0) * 10.0)
            .coerceIn(0.0, 10.0)
    }
}
