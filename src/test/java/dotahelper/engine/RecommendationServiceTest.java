package dotahelper.engine;

import dotahelper.data.ImportedMatchupRepository;
import dotahelper.model.EnemyPickSlot;
import dotahelper.model.EnemySlotRole;
import dotahelper.model.Hero;
import dotahelper.model.MatchupSource;
import dotahelper.model.PlayerRole;
import dotahelper.model.PrimaryAttribute;
import dotahelper.model.RecommendationRequest;
import dotahelper.model.RecommendationResult;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RecommendationServiceTest {
    @Test
    public void selectsRequestedLocalDataset() throws Exception {
        Hero candidateA = hero(1, "Candidate A");
        Hero candidateB = hero(2, "Candidate B");
        Hero enemy = hero(10, "Enemy");
        ImportedMatchupRepository dotabuff = repository(
            MatchupSource.Dotabuff,
            "dotabuff",
            "[{\"candidateHeroId\":1,\"enemyHeroId\":10,\"advantagePp\":5.0}," +
                "{\"candidateHeroId\":2,\"enemyHeroId\":10,\"advantagePp\":1.0}]"
        );
        ImportedMatchupRepository openDota = repository(
            MatchupSource.OpenDota,
            "opendota",
            "[{\"candidateHeroId\":1,\"enemyHeroId\":10,\"advantagePp\":-2.0}," +
                "{\"candidateHeroId\":2,\"enemyHeroId\":10,\"advantagePp\":8.0}]"
        );
        RecommendationService service = new RecommendationService(
            List.of(candidateA, candidateB, enemy),
            Map.of(MatchupSource.Dotabuff, dotabuff, MatchupSource.OpenDota, openDota)
        );

        List<RecommendationResult> dotabuffResult = service.recommend(request(enemy, MatchupSource.Dotabuff));
        List<RecommendationResult> openDotaResult = service.recommend(request(enemy, MatchupSource.OpenDota));

        assertEquals(List.of(MatchupSource.Dotabuff, MatchupSource.OpenDota), service.getAvailableSources());
        assertEquals(candidateA.getId(), dotabuffResult.get(0).getHero().getId());
        assertEquals(candidateB.getId(), openDotaResult.get(0).getHero().getId());
    }

    private static RecommendationRequest request(Hero enemy, MatchupSource source) {
        return new RecommendationRequest(
            List.of(new EnemyPickSlot(EnemySlotRole.Carry, enemy)),
            null,
            10,
            source,
            null
        );
    }

    private static ImportedMatchupRepository repository(
        MatchupSource expectedSource,
        String source,
        String records
    ) throws Exception {
        Path path = Files.createTempFile("dota2helper-source-", ".json");
        Files.writeString(
            path,
            "{\"source\":\"" + source + "\",\"records\":" + records + "}",
            StandardCharsets.UTF_8
        );
        path.toFile().deleteOnExit();
        return ImportedMatchupRepository.Companion.load(path, expectedSource);
    }

    private static Hero hero(int id, String name) {
        return new Hero(
            id,
            name.toLowerCase().replace(" ", "-"),
            name,
            PrimaryAttribute.Strength,
            Set.of(PlayerRole.Carry),
            List.of(name),
            ""
        );
    }
}
