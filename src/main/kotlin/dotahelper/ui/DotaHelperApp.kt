package dotahelper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dotahelper.engine.RecommendationService
import dotahelper.model.EnemyPickSlot
import dotahelper.model.EnemySlotRole
import dotahelper.model.Hero
import dotahelper.model.MatchupSource
import dotahelper.model.PerEnemyMatchup
import dotahelper.model.PrimaryAttribute
import dotahelper.model.RecommendationRequest
import dotahelper.model.RecommendationResult
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale

private val AppBackground = Color(0xFF111820)
private val PanelBackground = Color(0xFF1D2A35)
private val PanelAlt = Color(0xFF263642)
private val BorderColor = Color(0xFF3C4E5B)
private val TextMain = Color(0xFFEAF2F8)
private val TextMuted = Color(0xFF9FB1BF)
private val AccentGold = Color(0xFFE6B64B)
private val AccentGreen = Color(0xFF59B86B)
private val DangerRed = Color(0xFFB9544D)

private const val LIST_PREFIX_CUSTOM = "custom:"
private const val DEFAULT_HERO_LIST_ID = "${LIST_PREFIX_CUSTOM}all-heroes"

private data class HeroListSpec(
    val id: String,
    val name: String,
    val heroIds: Set<Int>,
)

private data class StoredHeroListSpec(
    val id: String,
    val name: String,
    val heroIds: List<Int>,
)

@Composable
fun DotaHelperApp(
    heroes: List<Hero>,
    recommendationService: RecommendationService,
) {
    MaterialTheme(
        colors = darkColors(
            primary = AccentGold,
            secondary = AccentGreen,
            background = AppBackground,
            surface = PanelBackground,
            onPrimary = Color(0xFF111111),
            onSecondary = Color(0xFF111111),
            onBackground = TextMain,
            onSurface = TextMain,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
            val availableSources = recommendationService.availableSources
            var enemySlots by remember { mutableStateOf(defaultEnemySlots()) }
            var activeSlotRole by remember { mutableStateOf<EnemySlotRole?>(null) }
            var matchupSource by remember(availableSources) {
                mutableStateOf<MatchupSource?>(
                    availableSources.firstOrNull { it == MatchupSource.Dotabuff }
                        ?: availableSources.firstOrNull(),
                )
            }
            var topLimit by remember { mutableStateOf(15) }
            var leftWidthRatio by remember { mutableStateOf(0.49f) }
            var topHeightRatio by remember { mutableStateOf(0.43f) }
            var isHeroListsDialogOpen by remember { mutableStateOf(false) }
            var heroLists by remember(heroes) { mutableStateOf(loadHeroLists(heroes)) }
            var selectedHeroListId by remember(heroes) { mutableStateOf(heroLists.first().id) }
            var recommendations by remember { mutableStateOf<List<RecommendationResult>>(emptyList()) }
            var status by remember(availableSources) {
                mutableStateOf(
                    if (availableSources.isEmpty()) "Нет локальных данных матчапов"
                    else "Выберите известных героев противника",
                )
            }
            var isLoading by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val selectedEnemyHeroIds = enemySlots.mapNotNull { it.hero?.id }.toSet()
            val selectedHeroList = heroLists.firstOrNull { it.id == selectedHeroListId } ?: heroLists.first()

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
            ) {
                val availableWidth = maxWidth
                val availableHeight = maxHeight
                val leftWidth = (availableWidth * leftWidthRatio).coerceAtLeast(420.dp)
                val topHeight = (availableHeight * topHeightRatio).coerceAtLeast(250.dp)

                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .width(leftWidth)
                            .fillMaxHeight(),
                    ) {
                        EnemyPickPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(topHeight),
                            slots = enemySlots,
                            activeSlotRole = activeSlotRole,
                            heroList = selectedHeroList,
                            heroLists = heroLists,
                            matchupSource = matchupSource,
                            matchupSources = availableSources,
                            isLoading = isLoading,
                            onSlotClick = { activeSlotRole = it },
                            onHeroListChange = { selectedHeroListId = it.id },
                            onSourceChange = { matchupSource = it },
                            onOpenHeroLists = { isHeroListsDialogOpen = true },
                            onRecommend = onRecommend@{
                                val source = matchupSource ?: return@onRecommend
                                scope.launch {
                                    isLoading = true
                                    status = "Расчет рекомендаций: ${source.label}..."
                                    recommendations = emptyList()
                                    runCatching {
                                        recommendationService.recommend(
                                            RecommendationRequest(
                                                enemyPick = enemySlots,
                                                playerRole = null,
                                                limit = topLimit,
                                                matchupSource = source,
                                                candidateHeroIds = selectedHeroList.heroIds,
                                            ),
                                        )
                                    }.onSuccess { result ->
                                        recommendations = result
                                        status = if (result.isEmpty()) {
                                            "Нет данных для выбранного пика"
                                        } else {
                                            "Готово: ${result.size} героев"
                                        }
                                    }.onFailure { error ->
                                        status = "Ошибка данных: ${error.message ?: error::class.simpleName}"
                                    }
                                    isLoading = false
                                }
                            },
                            onClear = {
                                enemySlots = defaultEnemySlots()
                                activeSlotRole = null
                                recommendations = emptyList()
                                status = if (availableSources.isEmpty()) "Нет локальных данных матчапов"
                                else "Выберите известных героев противника"
                            },
                        )

                        HorizontalSplitter(
                            modifier = Modifier.fillMaxWidth(),
                            onDrag = { delta ->
                                topHeightRatio = (topHeightRatio + (delta / availableHeight.value))
                                    .coerceIn(0.30f, 0.70f)
                            },
                        )

                        ResultsPanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            slots = enemySlots,
                            topLimit = topLimit,
                            recommendations = recommendations,
                            status = status,
                            isLoading = isLoading,
                            onTopLimitChange = { topLimit = it },
                        )
                    }

                    VerticalSplitter(
                        modifier = Modifier.fillMaxHeight(),
                        onDrag = { delta ->
                            leftWidthRatio = (leftWidthRatio + (delta / availableWidth.value))
                                .coerceIn(0.42f, 0.76f)
                        },
                    )

                    HeroPickerPanel(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        heroes = heroes,
                        enabled = activeSlotRole != null,
                        disabledHeroIds = selectedEnemyHeroIds,
                        activeSlot = enemySlots.firstOrNull { it.role == activeSlotRole },
                        onClearActiveSlot = {
                            val role = activeSlotRole ?: return@HeroPickerPanel
                            enemySlots = enemySlots.map { slot ->
                                if (slot.role == role) slot.copy(hero = null) else slot
                            }
                            recommendations = emptyList()
                        },
                        onHeroSelected = { hero ->
                            if (hero.id in selectedEnemyHeroIds) return@HeroPickerPanel
                            val role = activeSlotRole ?: return@HeroPickerPanel
                            enemySlots = enemySlots.map { slot ->
                                if (slot.role == role) slot.copy(hero = hero) else slot
                            }
                            activeSlotRole = null
                        },
                    )
                }

                if (isHeroListsDialogOpen) {
                    HeroListsDialog(
                        heroes = heroes,
                        heroLists = heroLists,
                        selectedHeroListId = selectedHeroListId,
                        onHeroListsChange = { updated ->
                            val nextLists = updated.ifEmpty { defaultHeroLists(heroes) }
                            heroLists = nextLists
                            saveHeroLists(updated)
                            if (nextLists.none { it.id == selectedHeroListId }) {
                                selectedHeroListId = nextLists.first().id
                            }
                        },
                        onSelectedHeroListIdChange = { selectedHeroListId = it },
                        onClose = { isHeroListsDialogOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun EnemyPickPanel(
    modifier: Modifier = Modifier,
    slots: List<EnemyPickSlot>,
    activeSlotRole: EnemySlotRole?,
    heroList: HeroListSpec,
    heroLists: List<HeroListSpec>,
    matchupSource: MatchupSource?,
    matchupSources: List<MatchupSource>,
    isLoading: Boolean,
    onSlotClick: (EnemySlotRole) -> Unit,
    onHeroListChange: (HeroListSpec) -> Unit,
    onSourceChange: (MatchupSource) -> Unit,
    onOpenHeroLists: () -> Unit,
    onRecommend: () -> Unit,
    onClear: () -> Unit,
) {
    Panel(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Вражеский пик", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DropdownSelector(
                    label = heroList.name,
                    options = heroLists,
                    optionLabel = { "${it.name} (${it.heroIds.size})" },
                    onSelect = onHeroListChange,
                )
                if (matchupSource != null) {
                    DropdownSelector(
                        label = matchupSource.label,
                        options = matchupSources,
                        optionLabel = { it.label },
                        onSelect = onSourceChange,
                    )
                } else {
                    Text("Нет данных матчапов", color = DangerRed, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            slots.forEach { slot ->
                EnemySlotCard(
                    modifier = Modifier.weight(1f),
                    slot = slot,
                    active = activeSlotRole == slot.role,
                    onClick = { onSlotClick(slot.role) },
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                enabled = !isLoading,
                onClick = onOpenHeroLists,
            ) {
                Text("Списки героев")
            }
            Spacer(Modifier.width(10.dp))
            Button(
                enabled = matchupSource != null && slots.any { it.hero != null } && !isLoading,
                onClick = onRecommend,
                colors = ButtonDefaults.buttonColors(backgroundColor = AccentGold),
            ) {
                Text("Подобрать")
            }
            Spacer(Modifier.width(10.dp))
            OutlinedButton(
                enabled = !isLoading,
                onClick = onClear,
            ) {
                Text("Очистить")
            }
        }
    }
}

@Composable
private fun EnemySlotCard(
    modifier: Modifier,
    slot: EnemyPickSlot,
    active: Boolean,
    onClick: () -> Unit,
) {
    val border = if (active) AccentGold else BorderColor
    Column(
        modifier = modifier
            .height(166.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(PanelAlt)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = slot.role.label,
            color = TextMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        HeroPortrait(
            hero = slot.hero,
            width = 96.dp,
            height = 54.dp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = slot.hero?.name ?: "Пусто",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ResultsPanel(
    modifier: Modifier,
    slots: List<EnemyPickSlot>,
    topLimit: Int,
    recommendations: List<RecommendationResult>,
    status: String,
    isLoading: Boolean,
    onTopLimitChange: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(recommendations) {
        if (recommendations.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    Panel(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Результат подбора", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(status, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownSelector(
                label = "Top $topLimit",
                options = listOf(5, 10, 15, 20, 30, 50),
                optionLabel = { "Top $it" },
                onSelect = onTopLimitChange,
            )
        }

        Spacer(Modifier.height(12.dp))
        ResultHeader()
        Spacer(Modifier.height(6.dp))

        if (recommendations.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (isLoading) "Загрузка..." else "Нет результатов", color = TextMuted)
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = 12.dp),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(recommendations, key = { it.hero.id }) { result ->
                        ResultRow(
                            result = result,
                            slots = slots,
                        )
                    }
                }
                VerticalScrollbar(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                    adapter = rememberScrollbarAdapter(listState),
                )
            }
        }
    }
}

@Composable
private fun ResultHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF18232C))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderCell("#", 34.dp)
        HeaderCell("Команда", 86.dp)
        HeaderCell("Сумма", 72.dp)
        HeaderCell("", 52.dp)
        HeaderCell("Герой", 118.dp)
        Text("Матчапы", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp) {
    Text(
        text = text,
        modifier = Modifier.width(width),
        color = TextMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

@Composable
private fun ResultRow(
    result: RecommendationResult,
    slots: List<EnemyPickSlot>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(PanelAlt)
            .border(1.dp, BorderColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val matchupValues = result.perEnemyMatchups.mapNotNull { it.advantagePp }
        val matchupSum = matchupValues.sum()
        Text("#${result.rank}", modifier = Modifier.width(34.dp), fontWeight = FontWeight.Bold)
        Text(
            result.teamCounterCoefficient.pp(),
            modifier = Modifier.width(86.dp),
            color = result.teamCounterCoefficient.scoreColor(),
            fontWeight = FontWeight.Bold,
        )
        Text(
            if (matchupValues.isEmpty()) "-" else matchupSum.pp(),
            modifier = Modifier.width(72.dp),
            color = if (matchupValues.isEmpty()) TextMuted else matchupSum.scoreColor(),
            fontWeight = FontWeight.Bold,
        )
        HeroPortrait(hero = result.hero, width = 46.dp, height = 28.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            result.hero.name,
            modifier = Modifier.width(112.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        MatchupMiniTable(
            slots = slots,
            matchups = result.perEnemyMatchups,
        )
    }
}

@Composable
private fun MatchupMiniTable(
    slots: List<EnemyPickSlot>,
    matchups: List<PerEnemyMatchup>,
) {
    val byRole = matchups.associateBy { it.enemySlotRole }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            slots.forEach { slot ->
                HeroPortrait(hero = slot.hero, width = 36.dp, height = 22.dp)
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            slots.forEach { slot ->
                val value = byRole[slot.role]?.advantagePp
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF18232C)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = value?.pp(short = true) ?: "-",
                        color = value?.scoreColor() ?: TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPickerPanel(
    modifier: Modifier,
    heroes: List<Hero>,
    enabled: Boolean,
    disabledHeroIds: Set<Int>,
    activeSlot: EnemyPickSlot?,
    onClearActiveSlot: () -> Unit,
    onHeroSelected: (Hero) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(search, heroes) {
        val query = search.trim().lowercase()
        if (query.isBlank()) heroes else heroes.filter { hero ->
            hero.name.lowercase().contains(query) || hero.aliases.any { it.lowercase().contains(query) }
        }
    }

    Panel(modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("БЫСТРЫЙ ПОИСК", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        enabled = enabled && activeSlot?.hero != null,
                        onClick = onClearActiveSlot,
                    ) {
                        Text("Очистить слот")
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Начните вводить текст...") },
                    enabled = enabled,
                )
                Spacer(Modifier.height(12.dp))

                val listState = rememberLazyListState()
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = 12.dp),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PrimaryAttribute.entries.forEach { attribute ->
                            val groupHeroes = filtered.filter { it.primaryAttribute == attribute }
                            if (groupHeroes.isNotEmpty()) {
                                item(attribute.name) {
                                    AttributeGroup(
                                        attribute = attribute,
                                        heroes = groupHeroes,
                                        enabled = enabled,
                                        disabledHeroIds = disabledHeroIds,
                                        onHeroSelected = { hero ->
                                            onHeroSelected(hero)
                                            search = ""
                                        },
                                    )
                                }
                            }
                        }
                    }
                    VerticalScrollbar(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight(),
                        adapter = rememberScrollbarAdapter(listState),
                    )
                }
            }

            if (!enabled) {
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PanelBackground.copy(alpha = 0.72f))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {},
                        ),
                )
            }
        }
    }
}

@Composable
private fun AttributeGroup(
    attribute: PrimaryAttribute,
    heroes: List<Hero>,
    enabled: Boolean,
    disabledHeroIds: Set<Int>,
    onHeroSelected: (Hero) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(attribute.color()),
            )
            Spacer(Modifier.width(8.dp))
            Text(attribute.label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                heroes.forEach { hero ->
                    val heroEnabled = enabled && hero.id !in disabledHeroIds
                    HeroIconButton(
                        hero = hero,
                        enabled = heroEnabled,
                        onClick = { onHeroSelected(hero) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroIconButton(
    hero: Hero,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = 58.dp, height = 34.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(PanelBackground)
            .border(1.dp, Color.Black.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        HeroPortrait(hero = hero, width = 58.dp, height = 34.dp)
        if (!enabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PanelBackground.copy(alpha = 0.68f)),
            )
        }
    }
}

@Composable
private fun HeroPortrait(
    hero: Hero?,
    width: Dp,
    height: Dp,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF111820))
            .border(1.dp, Color.Black.copy(alpha = 0.35f), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (hero == null) {
            Text("-", color = TextMuted, fontSize = 13.sp)
        } else {
            val bitmap by rememberUrlImage(hero.imageUrl)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = hero.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    hero.name.take(2).uppercase(),
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun VerticalSplitter(
    modifier: Modifier = Modifier,
    onDrag: (Float) -> Unit,
) {
    Box(
        modifier = modifier
            .width(10.dp)
            .padding(horizontal = 3.dp)
            .background(BorderColor.copy(alpha = 0.55f))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x)
                }
            },
    )
}

@Composable
private fun HorizontalSplitter(
    modifier: Modifier = Modifier,
    onDrag: (Float) -> Unit,
) {
    Box(
        modifier = modifier
            .height(10.dp)
            .padding(vertical = 3.dp)
            .background(BorderColor.copy(alpha = 0.55f))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.y)
                }
            },
    )
}

@Composable
private fun HeroListsDialog(
    heroes: List<Hero>,
    heroLists: List<HeroListSpec>,
    selectedHeroListId: String,
    onHeroListsChange: (List<HeroListSpec>) -> Unit,
    onSelectedHeroListIdChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    var editingListId by remember(selectedHeroListId) { mutableStateOf(selectedHeroListId) }
    val editingList = heroLists.firstOrNull { it.id == editingListId } ?: heroLists.first()
    var listName by remember(editingListId) { mutableStateOf(editingList.name) }
    var selectedHeroIds by remember(editingListId) { mutableStateOf(editingList.heroIds) }
    var search by remember { mutableStateOf("") }
    val filtered = remember(search, heroes) {
        val query = search.trim().lowercase()
        if (query.isBlank()) heroes else heroes.filter { hero ->
            hero.name.lowercase().contains(query) || hero.aliases.any { it.lowercase().contains(query) }
        }
    }

    fun saveCurrentList(closeAfterSave: Boolean) {
        val cleanedName = listName.trim().ifBlank { "Новый список" }
        val updated = heroLists.map { list ->
            if (list.id == editingListId) list.copy(name = cleanedName, heroIds = selectedHeroIds) else list
        }
        onHeroListsChange(updated)
        onSelectedHeroListIdChange(editingListId)
        if (closeAfterSave) onClose()
    }

    DialogWindow(
        onCloseRequest = onClose,
        title = "Dota2Helper - списки героев",
        state = rememberDialogState(width = 1500.dp, height = 750.dp),
        resizable = true,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = PanelBackground,
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                OutlinedTextField(
                    value = listName,
                    onValueChange = { listName = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Имя списка") },
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DropdownSelector(
                            label = editingList.name,
                            options = heroLists,
                            optionLabel = { "${it.name} (${it.heroIds.size})" },
                            onSelect = {
                                editingListId = it.id
                                onSelectedHeroListIdChange(it.id)
                            },
                        )
                        OutlinedButton(
                            onClick = {
                                val newList = HeroListSpec(
                                    id = "$LIST_PREFIX_CUSTOM${System.currentTimeMillis()}",
                                    name = "Новый список",
                                    heroIds = emptySet(),
                                )
                                onHeroListsChange(heroLists + newList)
                                editingListId = newList.id
                                onSelectedHeroListIdChange(newList.id)
                            },
                        ) {
                            Text("Создать список")
                        }
                        OutlinedButton(
                            enabled = heroLists.size > 1,
                            onClick = {
                                val updated = heroLists.filterNot { it.id == editingListId }
                                val nextSelection = updated.firstOrNull()?.id ?: return@OutlinedButton
                                onHeroListsChange(updated)
                                editingListId = nextSelection
                                onSelectedHeroListIdChange(nextSelection)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                        ) {
                            Text("Удалить")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Выбрано: ${selectedHeroIds.size}", color = TextMuted, fontSize = 12.sp)
                        OutlinedButton(onClick = { selectedHeroIds = emptySet() }) {
                            Text("Очистить")
                        }
                        Button(onClick = { saveCurrentList(closeAfterSave = false) }) {
                            Text("Сохранить")
                        }
                        Button(onClick = { saveCurrentList(closeAfterSave = true) }, colors = ButtonDefaults.buttonColors(backgroundColor = AccentGold)) {
                            Text("Готово")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text("БЫСТРЫЙ ПОИСК", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Начните вводить текст...") },
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    PrimaryAttribute.entries.forEach { attribute ->
                        HeroListAttributeColumn(
                            modifier = Modifier.weight(1f),
                            attribute = attribute,
                            heroes = filtered.filter { it.primaryAttribute == attribute },
                            selectedHeroIds = selectedHeroIds,
                            onToggleHero = { hero ->
                                selectedHeroIds = if (hero.id in selectedHeroIds) {
                                    selectedHeroIds - hero.id
                                } else {
                                    selectedHeroIds + hero.id
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroListAttributeColumn(
    modifier: Modifier,
    attribute: PrimaryAttribute,
    heroes: List<Hero>,
    selectedHeroIds: Set<Int>,
    onToggleHero: (Hero) -> Unit,
) {
    Column(modifier = modifier.fillMaxHeight()) {
        Row(
            modifier = Modifier.height(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(attribute.color()),
            )
            Spacer(Modifier.width(8.dp))
            Text(attribute.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        val state = rememberLazyGridState()
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 46.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 10.dp),
                state = state,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                gridItems(heroes, key = { it.id }) { hero ->
                    SelectableHeroIcon(
                        hero = hero,
                        selected = hero.id in selectedHeroIds,
                        onClick = { onToggleHero(hero) },
                    )
                }
            }
            VerticalScrollbar(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
                adapter = rememberScrollbarAdapter(state),
            )
        }
    }
}

@Composable
private fun SelectableHeroIcon(
    hero: Hero,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 62.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF0C151C))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AccentGold else Color.Black.copy(alpha = 0.42f),
                shape = RoundedCornerShape(3.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        HeroPortrait(hero = hero, width = 44.dp, height = 62.dp)
        if (!selected) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f)))
        }
    }
}

@Composable
private fun Panel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PanelBackground)
            .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
            .padding(12.dp),
        content = content,
    )
}

@Composable
private fun <T> DropdownSelector(
    label: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                ) {
                    Text(optionLabel(option))
                }
            }
        }
    }
}

private fun defaultEnemySlots(): List<EnemyPickSlot> =
    EnemySlotRole.entries.map { EnemyPickSlot(it) }

private fun defaultHeroLists(heroes: List<Hero>): List<HeroListSpec> =
    listOf(
        HeroListSpec(
            id = DEFAULT_HERO_LIST_ID,
            name = "Все герои",
            heroIds = heroes.map { it.id }.toSet(),
        ),
    )

private fun loadHeroLists(heroes: List<Hero>): List<HeroListSpec> {
    val defaults = defaultHeroLists(heroes)
    val validHeroIds = heroes.map { it.id }.toSet()
    val path = heroListsStoragePath()
    if (!Files.exists(path)) return defaults

    return runCatching {
        val type = object : TypeToken<List<StoredHeroListSpec>>() {}.type
        val stored: List<StoredHeroListSpec> = Gson().fromJson(Files.readString(path), type) ?: emptyList()
        val custom = stored
            .filter { it.id.startsWith(LIST_PREFIX_CUSTOM) }
            .distinctBy { it.id }
            .mapNotNull { saved ->
                val ids = saved.heroIds.filter { it in validHeroIds }.toSet()
                val name = saved.name.trim().ifBlank { return@mapNotNull null }
                HeroListSpec(
                    id = saved.id,
                    name = name,
                    heroIds = ids,
                )
            }
        custom.ifEmpty { defaults }
    }.getOrElse {
        defaults
    }
}

private fun saveHeroLists(heroLists: List<HeroListSpec>) {
    runCatching {
        val path = heroListsStoragePath()
        Files.createDirectories(path.parent)
        val stored = heroLists.map { list ->
            StoredHeroListSpec(
                id = list.id,
                name = list.name,
                heroIds = list.heroIds.sorted(),
            )
        }
        Files.writeString(path, Gson().toJson(stored))
    }
}

private fun heroListsStoragePath(): Path =
    Paths.get(System.getProperty("user.home"), ".dota2helper", "hero_lists.json")

private fun PrimaryAttribute.color(): Color =
    when (this) {
        PrimaryAttribute.Strength -> Color(0xFFD65345)
        PrimaryAttribute.Agility -> Color(0xFF40C767)
        PrimaryAttribute.Intelligence -> Color(0xFF3FB6E8)
        PrimaryAttribute.Universal -> Color(0xFFE1A64A)
    }

private fun Double.pp(short: Boolean = false): String {
    val pattern = if (short) "%+.1f" else "%+.2f"
    return pattern.format(Locale.US, this)
}

private fun Double.scoreColor(): Color =
    when {
        this > 0.25 -> AccentGreen
        this < -0.25 -> DangerRed
        else -> TextMuted
    }
