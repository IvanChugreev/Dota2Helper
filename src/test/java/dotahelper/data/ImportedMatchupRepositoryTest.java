package dotahelper.data;

import dotahelper.model.MatchupSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ImportedMatchupRepositoryTest {
    @Test
    public void loadsLegacyDotabuffDataset() throws Exception {
        Path path = writeJson("""
            {
              "source": "dotabuff",
              "generatedAt": "2026-01-01T00:00:00Z",
              "records": [
                {"candidateHeroId": 1, "enemyHeroId": 2, "advantagePp": 4.25, "gamesPlayed": 100}
              ]
            }
            """);

        ImportedMatchupRepository repository =
            ImportedMatchupRepository.Companion.load(path, MatchupSource.Dotabuff);

        assertEquals(MatchupSource.Dotabuff, repository.getSource());
        assertEquals(1, repository.getSize());
        assertEquals(4.25, repository.find(1, 2).getAdvantagePp(), 0.001);
        assertNull(repository.find(2, 1));
    }

    @Test
    public void loadsOpenDotaMetaAndOptionalRawWins() throws Exception {
        Path path = writeJson("""
            {
              "schemaVersion": 1,
              "source": "opendota",
              "generatedAt": "2026-01-02T00:00:00Z",
              "heroMeta": [{"heroId": 1, "gamesPlayed": 1000, "wins": 520}],
              "records": [
                {
                  "candidateHeroId": 1,
                  "enemyHeroId": 2,
                  "gamesPlayed": 200,
                  "candidateWins": 120,
                  "candidateWinrateVsEnemy": 60.0,
                  "advantagePp": 8.0
                }
              ]
            }
            """);

        ImportedMatchupRepository repository =
            ImportedMatchupRepository.Companion.load(path, MatchupSource.OpenDota);

        assertEquals(MatchupSource.OpenDota, repository.getSource());
        assertEquals("2026-01-02T00:00:00Z", repository.getGeneratedAt());
        assertEquals(1000, repository.getMetaStats().get(1).getGamesPlayed());
        assertEquals(120, repository.find(1, 2).getCandidateWins().intValue());
        assertEquals(8.0, repository.find(1, 2).getAdvantagePp(), 0.001);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsDatasetWithDifferentSource() throws Exception {
        Path path = writeJson("{\"source\":\"dotabuff\",\"records\":[{\"candidateHeroId\":1,\"enemyHeroId\":2,\"advantagePp\":1.0}]}");
        ImportedMatchupRepository.Companion.load(path, MatchupSource.OpenDota);
    }

    private static Path writeJson(String json) throws Exception {
        Path path = Files.createTempFile("dota2helper-matchups-", ".json");
        Files.writeString(path, json, StandardCharsets.UTF_8);
        path.toFile().deleteOnExit();
        return path;
    }
}
