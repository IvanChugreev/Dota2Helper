package dotahelper

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import dotahelper.data.HeroCatalog
import dotahelper.data.ImportedMatchupRepository
import dotahelper.engine.RecommendationService
import dotahelper.model.MatchupSource
import dotahelper.ui.DotaHelperApp

fun main() = application {
    val heroes = HeroCatalog.loadHeroes()
    val datasets = MatchupSource.entries.associateWith { source ->
        ImportedMatchupRepository.loadDefault(source)
    }
    val service = RecommendationService(
        heroes = heroes,
        datasets = datasets,
    )

    Window(
        onCloseRequest = ::exitApplication,
        title = "Dota 2 Counter Pick Helper",
        state = WindowState(width = 1500.dp, height = 940.dp),
    ) {
        DotaHelperApp(
            heroes = heroes,
            recommendationService = service,
        )
    }
}
