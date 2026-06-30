package dotahelper.model

enum class PrimaryAttribute(val label: String) {
    Strength("Сила"),
    Agility("Ловкость"),
    Intelligence("Интеллект"),
    Universal("Универсальные"),
}

enum class PlayerRole(val label: String) {
    Carry("Carry"),
    Mid("Mid"),
    Offlane("Offlane"),
    SoftSupport("Soft Support"),
    HardSupport("Hard Support"),
}

enum class EnemySlotRole(val label: String) {
    HardSupport("Hard Support"),
    SoftSupport("Soft Support"),
    Offlane("Offlane"),
    Mid("Mid"),
    Carry("Carry"),
}

enum class MatchupSource(val label: String) {
    Dotabuff("Dotabuff"),
    OpenDota("OpenDota"),
}

data class Hero(
    val id: Int,
    val slug: String,
    val name: String,
    val primaryAttribute: PrimaryAttribute,
    val positions: Set<PlayerRole>,
    val aliases: List<String>,
    val imageUrl: String,
)

data class EnemyPickSlot(
    val role: EnemySlotRole,
    val hero: Hero? = null,
)

data class HeroMetaStats(
    val heroId: Int,
    val gamesPlayed: Int,
    val wins: Int,
) {
    val winRate: Double
        get() = if (gamesPlayed > 0) wins.toDouble() / gamesPlayed.toDouble() else 0.5
}

data class MatchupStat(
    val candidateHeroId: Int,
    val enemyHeroId: Int,
    val gamesPlayed: Int,
    val candidateWins: Int?,
    val advantagePp: Double? = null,
) {
    val winRate: Double?
        get() = candidateWins?.let { wins ->
            if (gamesPlayed > 0) wins.toDouble() / gamesPlayed.toDouble() else null
        }
}

data class RecommendationRequest(
    val enemyPick: List<EnemyPickSlot>,
    val playerRole: PlayerRole?,
    val limit: Int,
    val matchupSource: MatchupSource = MatchupSource.Dotabuff,
    val candidateHeroIds: Set<Int>? = null,
)

data class PerEnemyMatchup(
    val enemySlotRole: EnemySlotRole,
    val enemyHero: Hero?,
    val advantagePp: Double?,
)

data class RecommendationResult(
    val rank: Int,
    val hero: Hero,
    val teamCounterCoefficient: Double,
    val perEnemyMatchups: List<PerEnemyMatchup>,
    val finalScore: Double,
    val dataCoverage: Double,
)
