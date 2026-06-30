package dotahelper.engine;

import dotahelper.model.EnemyPickSlot;
import dotahelper.model.EnemySlotRole;
import dotahelper.model.Hero;
import dotahelper.model.HeroMetaStats;
import dotahelper.model.MatchupSource;
import dotahelper.model.MatchupStat;
import dotahelper.model.PerEnemyMatchup;
import dotahelper.model.PlayerRole;
import dotahelper.model.PrimaryAttribute;
import dotahelper.model.RecommendationRequest;
import dotahelper.model.RecommendationResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kotlin.jvm.functions.Function2;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RecommendationEngineTest {
    private final Hero carryA = hero(1, "Carry A", PlayerRole.Carry);
    private final Hero carryB = hero(2, "Carry B", PlayerRole.Carry);
    private final Hero midOnly = hero(3, "Mid Only", PlayerRole.Mid);
    private final Hero enemyA = hero(10, "Enemy A", PlayerRole.Carry);
    private final Hero enemyB = hero(11, "Enemy B", PlayerRole.Mid);

    @Test
    public void returnsEmptyResultWhenNoEnemyHeroesAreVisible() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, carryB),
            Map.of(),
            request(Arrays.asList((Hero) null), PlayerRole.Carry),
            (candidate, enemy) -> null
        );

        assertTrue(result.isEmpty());
    }

    @Test
    public void filtersCandidatesByPlayerRole() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, midOnly, enemyA),
            meta(),
            request(List.of(enemyA), PlayerRole.Carry),
            (candidate, enemy) -> candidate == carryA.getId() && enemy == enemyA.getId()
                ? imported(candidate, enemy, 4.0)
                : null
        );

        assertEquals(List.of(carryA.getId()), result.stream().map(row -> row.getHero().getId()).toList());
    }

    @Test
    public void usesImportedAdvantageOverComputedOpenDotaWinrate() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, carryB, enemyA),
            meta(Map.entry(carryA.getId(), new HeroMetaStats(carryA.getId(), 100, 50))),
            request(List.of(enemyA), PlayerRole.Carry),
            (candidate, enemy) -> {
                if (candidate == carryA.getId()) {
                    return imported(candidate, enemy, 8.0);
                }
                if (candidate == carryB.getId()) {
                    return new MatchupStat(candidate, enemy, 1000, 550, null);
                }
                return null;
            }
        );

        assertEquals(carryA.getId(), result.get(0).getHero().getId());
        assertEquals(8.0, result.get(0).getTeamCounterCoefficient(), 0.001);
    }

    @Test
    public void keepsPartialEnemyPickAndReportsCoverage() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, enemyA, enemyB),
            meta(),
            request(Arrays.asList(enemyA, null, enemyB), PlayerRole.Carry),
            (candidate, enemy) -> candidate == carryA.getId() && enemy == enemyA.getId()
                ? imported(candidate, enemy, 3.0)
                : null
        );

        assertEquals(1, result.size());
        assertEquals(0.5, result.get(0).getDataCoverage(), 0.001);
        List<Double> values = result.get(0).getPerEnemyMatchups().stream()
            .map(PerEnemyMatchup::getAdvantagePp)
            .toList();
        assertEquals(Arrays.asList(3.0, null, null), values);
    }

    @Test
    public void respectsTopLimit() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, carryB, enemyA),
            meta(),
            request(List.of(enemyA), PlayerRole.Carry, 1),
            (candidate, enemy) -> imported(candidate, enemy, candidate.doubleValue())
        );

        assertEquals(1, result.size());
        assertEquals(carryB.getId(), result.get(0).getHero().getId());
    }

    @Test
    public void importedDataCanRankWithoutMetaStats() {
        List<RecommendationResult> result = recommend(
            List.of(carryA, carryB, enemyA, enemyB),
            Map.of(),
            request(Arrays.asList(enemyA, enemyB), PlayerRole.Carry, 5),
            (candidate, enemy) -> {
                if (candidate == carryA.getId() && enemy == enemyA.getId()) {
                    return imported(candidate, enemy, 4.0);
                }
                if (candidate == carryA.getId() && enemy == enemyB.getId()) {
                    return imported(candidate, enemy, 6.0);
                }
                if (candidate == carryB.getId() && enemy == enemyA.getId()) {
                    return imported(candidate, enemy, 1.0);
                }
                if (candidate == carryB.getId() && enemy == enemyB.getId()) {
                    return imported(candidate, enemy, 2.0);
                }
                return null;
            }
        );

        assertEquals(carryA.getId(), result.get(0).getHero().getId());
        assertEquals(5.0, result.get(0).getTeamCounterCoefficient(), 0.001);
        assertEquals(1.0, result.get(0).getDataCoverage(), 0.001);
    }

    private static List<RecommendationResult> recommend(
        List<Hero> heroes,
        Map<Integer, HeroMetaStats> meta,
        RecommendationRequest request,
        Function2<Integer, Integer, MatchupStat> matchupFor
    ) {
        return RecommendationEngine.INSTANCE.recommend(heroes, meta, request, matchupFor);
    }

    private static Hero hero(int id, String name, PlayerRole... roles) {
        return new Hero(
            id,
            name.toLowerCase().replace(" ", "-"),
            name,
            PrimaryAttribute.Strength,
            Set.of(roles),
            List.of(name),
            ""
        );
    }

    private static RecommendationRequest request(List<Hero> enemies, PlayerRole role) {
        return request(enemies, role, 10);
    }

    private static RecommendationRequest request(List<Hero> enemies, PlayerRole role, int limit) {
        EnemySlotRole[] roles = EnemySlotRole.values();
        List<EnemyPickSlot> slots = new ArrayList<>();
        for (int index = 0; index < enemies.size(); index++) {
            slots.add(new EnemyPickSlot(roles[index], enemies.get(index)));
        }
        return new RecommendationRequest(slots, role, limit, MatchupSource.Dotabuff, null);
    }

    @SafeVarargs
    private static Map<Integer, HeroMetaStats> meta(Map.Entry<Integer, HeroMetaStats>... entries) {
        return Map.ofEntries(entries);
    }

    private static MatchupStat imported(int candidate, int enemy, double advantage) {
        return new MatchupStat(candidate, enemy, 10000, null, advantage);
    }
}
