package com.aprovecha.app.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.DrawableRes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.*
import com.aprovecha.app.R
import com.aprovecha.app.camera.ScanMode
import com.aprovecha.app.data.DEMO_KITCHEN
import com.aprovecha.app.data.HOME_KITCHEN
import com.aprovecha.app.domain.*
import com.aprovecha.app.notifications.ExpiryReminders
import java.time.LocalDate

private enum class Tab(val route: String, val title: String, @param:DrawableRes val icon: Int) {
    TODAY("today", "Hoy", R.drawable.ic_house),
    INVENTORY("inventory", "Cocina", R.drawable.ic_refrigerator),
    RECIPES("recipes", "Recetas", R.drawable.ic_book_open),
    PLAN("plan", "Plan", R.drawable.ic_calendar_days),
    SHOPPING("shopping", "Compra", R.drawable.ic_shopping_basket),
}

private const val MEAL_QUERY = "?day={day}&slot={slot}"
private val mealArguments = listOf(
    navArgument("day") { type = NavType.StringType; defaultValue = "" },
    navArgument("slot") { type = NavType.StringType; defaultValue = "" },
)
private val scheduleArguments = mealArguments + navArgument("fixed") {
    type = NavType.BoolType
    defaultValue = false
}

private fun MealKey.query() = "day=$date&slot=${slot.name}"
private fun NavBackStackEntry.mealKey(): MealKey? {
    val day = arguments?.getString("day")?.takeIf(String::isNotEmpty) ?: return null
    val slot = MealSlot.entries.firstOrNull { it.name == arguments?.getString("slot") } ?: return null
    return MealKey(LocalDate.parse(day), slot)
}

private fun recipePath(base: String, id: String, portions: Int? = null, meal: MealKey? = null): String =
    "$base/$id" + (portions?.let { "/$it" } ?: "") + (meal?.let { "?${it.query()}" } ?: "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AprovechaApp(
    vm: KitchenViewModel,
    book: RecipeBook,
    reminders: ExpiryReminders? = null,
    openAgendaOnLaunch: Boolean = false,
    onAgendaOpened: () -> Unit = {},
    scanner: ScannerContent = @Composable { mode, code, onCode, onText, back ->
        ScannerScreen(mode, code, onCode, onText, back)
    },
) {
    val state by vm.inventory.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val codeStatus by vm.codeStatus.collectAsStateWithLifecycle()
    val dateReading by vm.dateReading.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { it.route == route }
    val isDemo = state.kitchen == DEMO_KITCHEN
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    val widthDp = with(density) { windowWidth.toDp() }
    val rail = widthDp >= 840.dp
    val compactTabs = widthDp < 360.dp || density.fontScale >= 1.35f
    val recommendations = remember(book, state.lots, state.today) { matches(book, state.lots, state.today) }
    val agenda = remember(state.lots, state.today) { KitchenAgenda(state.lots, state.today) }
    val snackbar = remember { SnackbarHostState() }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var menu by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }

    fun add(scanFirst: Boolean = false) {
        if (busy) return
        vm.begin()
        nav.navigate("food") { launchSingleTop = true }
        if (scanFirst) nav.navigate("scanCode")
    }

    fun visit(target: Tab) {
        if (tab == target) return
        nav.navigate(target.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = tab != null }
            launchSingleTop = true
            restoreState = target != Tab.TODAY
        }
    }

    fun showMeal(meal: PlannedMeal) {
        nav.navigate(recipePath("recipe", meal.recipeId, meal = meal.key))
    }

    fun schedule(id: String, servings: Int, meal: MealKey? = null, fixed: Boolean = false) {
        val query = if (meal == null) "?fixed=$fixed" else "?${meal.query()}&fixed=$fixed"
        nav.navigate("schedule/$id/$servings$query")
    }

    LaunchedEffect(openAgendaOnLaunch, state.loading, state.kitchen) {
        if (openAgendaOnLaunch && !state.loading) {
            if (state.kitchen == HOME_KITCHEN) nav.navigate("agenda/${AgendaView.SOON.name}") {
                launchSingleTop = true
            }
            onAgendaOpened()
        }
    }
    LaunchedEffect(state.kitchen) {
        if (state.kitchen == DEMO_KITCHEN) reminders?.clearNotification()
    }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.dismissMessage()
        }
    }
    if (reset) {
        AlertDialog(
            onDismissRequest = { reset = false },
            title = { Text("¿Reiniciar la cocina de ejemplo?") },
            text = { Text("Se borrarán los cambios que hiciste en la demo.") },
            confirmButton = { TextButton({ reset = false; vm.open(DEMO_KITCHEN, reset = true) }) { Text("Reiniciar demo") } },
            dismissButton = { TextButton({ reset = false }) { Text("Cancelar") } },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (state.kitchen != null) {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (tab != null) Image(painterResource(R.drawable.ic_market_mark), contentDescription = null,
                                modifier = Modifier.size(34.dp))
                            Column {
                                Text("Aprovecha", color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.headlineSmall)
                                if (isDemo) Text("Cocina de ejemplo", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        if (route != null && tab == null) IconButton({ back?.onBackPressed() }) {
                            AppIcon(R.drawable.ic_arrow_left, description = "Atrás")
                        }
                    },
                    actions = {
                        if (tab != null) {
                            IconButton({ menu = true }, enabled = !busy) {
                                AppIcon(R.drawable.ic_ellipsis_vertical, description = "Opciones de cocina")
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Actividad de cocina") }, onClick = {
                                    menu = false
                                    nav.navigate("history")
                                })
                                DropdownMenuItem(text = { Text("Fotos y licencias") },
                                    leadingIcon = { AppIcon(R.drawable.ic_info) }, onClick = {
                                        menu = false
                                        nav.navigate("credits")
                                    })
                                if (!isDemo && reminders != null) {
                                    DropdownMenuItem(text = { Text("Recordatorios") },
                                        leadingIcon = { AppIcon(R.drawable.ic_bell) }, onClick = {
                                            menu = false
                                            nav.navigate("reminders")
                                        })
                                }
                                if (isDemo) {
                                    DropdownMenuItem(text = { Text("Salir de la demo") }, onClick = {
                                        menu = false
                                        vm.open(HOME_KITCHEN)
                                    })
                                    DropdownMenuItem(text = { Text("Reiniciar demo") }, onClick = {
                                        menu = false
                                        reset = true
                                    })
                                } else {
                                    DropdownMenuItem(text = { Text("Abrir cocina de ejemplo") }, onClick = {
                                        menu = false
                                        vm.open(DEMO_KITCHEN)
                                    })
                                }
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (state.kitchen != null) {
                val hasTabs = !rail && tab != null
                val hasEntryActions = tab == Tab.TODAY || tab == Tab.INVENTORY || route == "stock/{focus}"
                Column {
                    if (hasEntryActions) {
                        StockEntryBar(
                            enabled = !busy,
                            hasTabs = hasTabs,
                            manual = { add() },
                            scan = { add(scanFirst = true) },
                        )
                    }
                    if (hasTabs) KitchenTabs(tab, compactTabs, ::visit)
                }
            }
        },
    ) { insets ->
        Row(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
            if (rail && tab != null && state.kitchen != null) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { target ->
                        NavigationRailItem(selected = tab == target, onClick = { visit(target) },
                            icon = { AppIcon(target.icon) }, label = { Text(target.title) })
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when {
                    state.loading -> Page { CircularProgressIndicator() }
                    state.error -> Page {
                        Title("No se pudo abrir la cocina")
                        Primary("Reintentar", onClick = vm::retryInventory)
                    }
                    state.kitchen == null -> Welcome(busy, vm)
                    else -> NavHost(nav, startDestination = Tab.TODAY.route) {
                        composable(Tab.TODAY.route) {
                            TodayScreen(state, recommendations, book, vm.groceries, agenda,
                                openAgenda = { nav.navigate("agenda/${it.name}") },
                                openLot = { nav.navigate("lot/$it") },
                                details = { nav.navigate("recipe/$it") },
                                catalog = { visit(Tab.RECIPES) }, shop = { visit(Tab.SHOPPING) }, openMeal = ::showMeal)
                        }
                        composable(Tab.INVENTORY.route) {
                            InventoryScreen(state, book::aliases, groceries = vm.groceries) { nav.navigate("lot/$it") }
                        }
                        composable("agenda/{view}") { screen ->
                            val mode = AgendaView.entries.firstOrNull { it.name == screen.arguments?.getString("view") }
                                ?: AgendaView.SOON
                            val openReminders = if (!isDemo && reminders != null) ({ nav.navigate("reminders") }) else null
                            KitchenAgendaScreen(agenda, mode, vm.groceries, reminders = openReminders,
                                details = { nav.navigate("lot/$it") }, recipes = { nav.navigate("recipes/$it") }, add = { add() })
                        }
                        composable("stock/{focus}") { screen ->
                            val focus = StockFocus.entries.firstOrNull { it.name == screen.arguments?.getString("focus") } ?: StockFocus.ALL
                            InventoryScreen(state, book::aliases, focus = focus, groceries = vm.groceries) { nav.navigate("lot/$it") }
                        }
                        composable(Tab.RECIPES.route) {
                            RecipeCatalog(recommendations, book, null, state.extras.favorites) { nav.navigate("recipe/$it") }
                        }
                        composable("recipes/{ingredient}") { screen ->
                            RecipeCatalog(recommendations, book, screen.arguments?.getString("ingredient"), state.extras.favorites) {
                                nav.navigate("recipe/$it")
                            }
                        }
                        composable(Tab.PLAN.route) {
                            PlanScreen(state, book, ::showMeal,
                                chooseRecipe = { nav.navigate("plan-pick/${it.date}/${it.slot.name}") },
                                editMeal = { schedule(it.recipeId, it.servings, it.key, fixed = true) },
                                removeMeal = vm::removeMeal, toShopping = { needs ->
                                    vm.addGaps(needs) { visit(Tab.SHOPPING) }
                                })
                        }
                        composable(Tab.SHOPPING.route) {
                            ShoppingScreen(state, busy, vm::saveShopping, vm::setBought, vm::deleteShopping,
                                stock = {
                                    if (!busy) {
                                        vm.begin(purchase = it)
                                        nav.navigate("food")
                                    }
                                },
                                openPlan = { visit(Tab.PLAN) })
                        }
                        composable("reminders") { reminders?.let { ReminderSettings(it) } }
                        composable("history") {
                            HistoryScreen(state.extras.history, book) { nav.navigate("recipe/$it") }
                        }
                        composable("credits") { MediaCredits() }
                        composable("plan-pick/{day}/{slot}") { screen ->
                            val key = screen.mealKey() ?: return@composable
                            PlanRecipePicker(book) { schedule(it.id, it.servings, key, fixed = true) }
                        }
                        composable("schedule/{id}/{servings}$MEAL_QUERY&fixed={fixed}", scheduleArguments) { screen ->
                            val recipe = book.recipes.firstOrNull { it.id == screen.arguments?.getString("id") } ?: return@composable
                            val servings = screen.arguments?.getString("servings")?.toIntOrNull()?.coerceIn(1, 8) ?: recipe.servings
                            ScheduleMeal(recipe.forServings(servings), screen.mealKey(), state,
                                fixedKey = screen.arguments?.getBoolean("fixed") == true) {
                                vm.schedule(it) { visit(Tab.PLAN) }
                            }
                        }
                        composable("recipe/{id}$MEAL_QUERY", mealArguments) { screen ->
                            val recipe = book.recipes.firstOrNull { it.id == screen.arguments?.getString("id") } ?: return@composable
                            val planned = state.extras.meals.firstOrNull { it.key == screen.mealKey() && it.recipeId == recipe.id }
                            var servings by androidx.compose.runtime.saveable.rememberSaveable(recipe.id) {
                                mutableIntStateOf(recipe.servings)
                            }
                            val shownCount = planned?.servings ?: servings
                            val scaled = remember(recipe, shownCount, state.lots, state.today) {
                                matches(RecipeBook(book.ingredients, listOf(recipe.forServings(shownCount))), state.lots, state.today).single()
                            }
                            val favorite = recipe.id in state.extras.favorites
                            RecipeDetails(scaled, book, favorite, { vm.favorite(recipe.id, !favorite) },
                                servingsChanged = if (planned == null) { { servings = it } } else null,
                                schedule = { schedule(recipe.id, shownCount, planned?.key, fixed = planned?.cooked == false) },
                            buy = { vm.addGaps(it) }, cook = {
                                    nav.navigate(recipePath("cooking", recipe.id, shownCount, planned?.takeUnless(PlannedMeal::cooked)?.key))
                                })
                        }
                        composable("cooking/{id}/{servings}$MEAL_QUERY", mealArguments) { screen ->
                            val recipe = book.recipes.firstOrNull { it.id == screen.arguments?.getString("id") } ?: return@composable
                            val count = screen.arguments?.getString("servings")?.toIntOrNull()?.coerceIn(1, 8) ?: recipe.servings
                            GuidedCooking(recipe.forServings(count), book) {
                                nav.navigate(recipePath("confirm", recipe.id, count, screen.mealKey()))
                            }
                        }
                        composable("confirm/{id}/{servings}$MEAL_QUERY", mealArguments) { screen ->
                            val recipe = book.recipes.firstOrNull { it.id == screen.arguments?.getString("id") } ?: return@composable
                            val count = screen.arguments?.getString("servings")?.toIntOrNull()?.coerceIn(1, 8) ?: recipe.servings
                            val scaled = remember(recipe, count, state.lots, state.today) {
                                matches(RecipeBook(book.ingredients, listOf(recipe.forServings(count))), state.lots, state.today).single()
                            }
                            val meal = screen.mealKey()
                            ConfirmCooking(scaled, book, busy) { token, deductions ->
                                vm.cook(recipe.id, token, deductions, meal) {
                                    visit(if (meal == null) Tab.INVENTORY else Tab.PLAN)
                                }
                            }
                        }
                        composable("lot/{id}") { backStack ->
                            val id = backStack.arguments?.getString("id")?.toLongOrNull() ?: return@composable
                            LotScreen(state, id, vm, edit = {
                                vm.begin(it)
                                nav.navigate("food")
                            }, recipes = { nav.navigate("recipes/$it") })
                        }
                        composable("food") {
                            draft?.let { current ->
                                key(current.token) {
                                    FoodScreen(current, vm, busy, state.recent,
                                        book.ingredients.sortedBy { normalize(it.name) }.map { it.id to it.name },
                                        back = { nav.popBackStack() }, save = { vm.saveFood { nav.popBackStack() } },
                                        saveAndAdd = { vm.saveFood(addAnother = true) },
                                        scanCode = { nav.navigate("scanCode") }, scanDate = { nav.navigate("scanDate") },
                                        chooseProduct = { nav.navigate("productPicker") },
                                        codeSummary = {
                                            CodeSummary(current, codeStatus, { vm.readCode(current.barcode) }, vm::applySuggestion,
                                                pick = { nav.navigate("productPicker") }, photograph = { nav.navigate("packaging") },
                                                forget = vm::forgetDraftCode)
                                        })
                                }
                            }
                        }
                        composable("productPicker") {
                            ProductPicker(vm, draft?.barcode.orEmpty()) { nav.popBackStack() }
                        }
                        composable("packaging") {
                            draft?.let { PackagingScreen(vm, it) { nav.popBackStack() } }
                        }
                        composable("scanCode") {
                            scanner(ScanMode.BARCODE, draft?.barcode.orEmpty(), {
                                vm.readCode(it)
                                nav.popBackStack()
                            }, {}, { nav.popBackStack() })
                        }
                        composable("scanDate") {
                            scanner(ScanMode.DATE, "", {}, {
                                vm.readDate(it)
                                nav.navigate("reviewDate")
                            }, { nav.popBackStack() })
                        }
                        composable("reviewDate") {
                            ReviewDateScreen(dateReading, repeat = {
                                vm.clearDateReading()
                                nav.popBackStack()
                            }, back = {
                                vm.clearDateReading()
                                nav.popBackStack("food", inclusive = false)
                            }, confirm = { date, type ->
                                vm.confirmDate(date, type)
                                nav.popBackStack("food", inclusive = false)
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KitchenTabs(selected: Tab?, compact: Boolean, visit: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .selectableGroup().padding(horizontal = 8.dp),
            ) {
                Tab.entries.forEach { target ->
                    val active = target == selected
                    val foreground = if (active) colors.onTertiaryContainer else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).heightIn(min = 57.dp).selectable(active, role = Role.Tab) { visit(target) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val indicator = if (active) colors.tertiaryContainer else colors.surface
                        Box(
                            Modifier.size(width = 40.dp, height = 28.dp).background(indicator, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            AppIcon(target.icon, Modifier.size(20.dp), tint = foreground,
                                description = target.title.takeIf { compact && !active })
                        }
                        if (!compact || active) {
                            Text(target.title, color = foreground, style = MaterialTheme.typography.labelSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Welcome(busy: Boolean, vm: KitchenViewModel) {
    Page {
        MarketHeading("Aprovecha", "Tu inventario de cocina")
        Text("Lleva la cuenta de tus alimentos y encuentra recetas con lo que tienes en casa.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Primary("Empezar mi cocina", !busy) { vm.open(HOME_KITCHEN) }
        Secondary("Probar cocina de ejemplo", !busy) { vm.open(DEMO_KITCHEN) }
    }
}
