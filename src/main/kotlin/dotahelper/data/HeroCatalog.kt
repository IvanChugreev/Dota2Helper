package dotahelper.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import dotahelper.model.Hero
import dotahelper.model.PlayerRole
import dotahelper.model.PrimaryAttribute
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

object HeroCatalog {
    private val gson = Gson()
    private const val HEROES_RESOURCE = "/data/heroes.json"
    private const val POSITIONS_RESOURCE = "/data/hero_positions.json"
    private const val HERO_IMAGE_BASE = "https://cdn.cloudflare.steamstatic.com/apps/dota2/images/dota_react/heroes"

    fun loadHeroes(): List<Hero> {
        val heroDtos = readResource<Array<OpenDotaHeroDto>>(HEROES_RESOURCE).toList()
        val positionData = readResource<HeroPositionsDto>(POSITIONS_RESOURCE)

        return heroDtos
            .map { dto ->
                val imageName = dto.name.removePrefix("npc_dota_hero_")
                val slug = dto.localizedName.toDotabuffSlug()
                val aliases = buildList {
                    add(dto.localizedName)
                    add(slug)
                    add(imageName)
                    addAll(positionData.aliases[dto.id.toString()].orEmpty())
                }.distinct()

                Hero(
                    id = dto.id,
                    slug = slug,
                    name = dto.localizedName,
                    primaryAttribute = dto.primaryAttr.toPrimaryAttribute(),
                    positions = positionData.positionsFor(dto.id),
                    aliases = aliases,
                    imageUrl = "$HERO_IMAGE_BASE/$imageName.png",
                )
            }
            .sortedWith(compareBy<Hero> { it.primaryAttribute.ordinal }.thenBy { it.name })
    }

    private inline fun <reified T> readResource(path: String): T {
        val stream = HeroCatalog::class.java.getResourceAsStream(path)
            ?: error("Resource not found: $path")
        return InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
            gson.fromJson(reader, T::class.java)
        }
    }

    private fun HeroPositionsDto.positionsFor(heroId: Int): Set<PlayerRole> =
        positions
            .filterValues { ids -> heroId in ids }
            .keys
            .mapNotNull { it.toPlayerRoleOrNull() }
            .toSet()
            .ifEmpty { setOf(PlayerRole.Carry, PlayerRole.Mid, PlayerRole.Offlane, PlayerRole.SoftSupport, PlayerRole.HardSupport) }

    private fun String.toPrimaryAttribute(): PrimaryAttribute =
        when (this) {
            "str" -> PrimaryAttribute.Strength
            "agi" -> PrimaryAttribute.Agility
            "int" -> PrimaryAttribute.Intelligence
            "all" -> PrimaryAttribute.Universal
            else -> PrimaryAttribute.Universal
        }

    private fun String.toPlayerRoleOrNull(): PlayerRole? =
        when (this) {
            "carry" -> PlayerRole.Carry
            "mid" -> PlayerRole.Mid
            "offlane" -> PlayerRole.Offlane
            "softSupport" -> PlayerRole.SoftSupport
            "hardSupport" -> PlayerRole.HardSupport
            else -> null
        }

    private fun String.toDotabuffSlug(): String =
        lowercase()
            .replace("'", "")
            .replace(".", "")
            .replace(" ", "-")

    private data class OpenDotaHeroDto(
        val id: Int,
        val name: String,
        @SerializedName("localized_name")
        val localizedName: String,
        @SerializedName("primary_attr")
        val primaryAttr: String,
    )

    private data class HeroPositionsDto(
        val positions: Map<String, List<Int>>,
        val aliases: Map<String, List<String>> = emptyMap(),
    )
}

