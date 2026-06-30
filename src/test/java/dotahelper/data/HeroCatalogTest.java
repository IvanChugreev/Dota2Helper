package dotahelper.data;

import dotahelper.model.Hero;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HeroCatalogTest {
    @Test
    public void loadsFullHeroCatalogFromResources() {
        List<Hero> heroes = HeroCatalog.INSTANCE.loadHeroes();

        assertTrue("Expected a full Dota hero catalog", heroes.size() >= 120);
        assertTrue(heroes.stream().anyMatch(hero -> hero.getName().equals("Anti-Mage")));
        assertTrue(heroes.stream().allMatch(hero -> !hero.getPositions().isEmpty()));
        assertFalse(heroes.stream().anyMatch(hero -> hero.getImageUrl().isBlank()));
    }
}

