package com.aprovecha.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click as espressoClick
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aprovecha.app.camera.ScanMode
import com.aprovecha.app.data.*
import com.aprovecha.app.domain.Grocery
import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.PackageSize
import com.aprovecha.app.domain.RecipeBook
import com.aprovecha.app.domain.TextLine
import com.aprovecha.app.ui.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AprovechaUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val book = context.assets.open("recipes.json").bufferedReader().use { Json.decodeFromString<RecipeBook>(it.readText()) }
    private val products = context.assets.open("products.json").bufferedReader().use { Json.decodeFromString<List<Grocery>>(it.readText()) }
    private val clock = Clock.fixed(Instant.parse("2026-12-06T18:00:00Z"), ZoneOffset.UTC)
    private val database = Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build()
    private val repository = KitchenRepository(database, clock)
    private val vm = KitchenViewModel(repository, SavedStateHandle(),
        ProductCatalog { LookupResult.Offline }, book, products) { LocalDate.now(clock) }

    @After fun cleanUp() { database.close() }

    @Test fun manualEntryWorksAtLargeFontAndNarrowWidthWithEmptyState() {
        showApp(large = true)
        click("Empezar mi cocina")
        waitFor("Hoy en casa")
        compose.onNodeWithText("Añade lo que tienes en casa", substring = true).assertIsDisplayed()
        click("Añadir a mano")
        fill("Nombre", "Manzana de prueba")
        closeSoftKeyboard()
        click("Guardar alimento")
        waitFor("Hoy en casa")
        compose.onNodeWithContentDescription("Cocina").assertIsDisplayed().performClick()
        waitFor("Manzana de prueba")
        compose.onNodeWithText("Cantidad desconocida", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun scanReviewAndCookingKeepTheFormAndRefreshStock() {
        showApp()
        click("Probar cocina de ejemplo")
        waitFor("Tortilla de tomate y queso")
        click("Añadir a mano")
        fill("Cantidad (opcional)", "150")
        closeSoftKeyboard()
        click("Escanear código")
        click("Leer código de prueba")
        waitFor("Producto de tu cocina.")
        click("Escanear fecha")
        click("Volver del escáner")
        compose.onNodeWithText("150").assertExists()
        click("Escanear fecha")
        click("Leer texto de prueba")
        waitFor("5 de junio de 2027")
        compose.onNodeWithText("Confirmar fecha").assertIsNotEnabled()
        click("6 de mayo de 2027")
        click("Confirmar fecha")
        waitFor("06/05/2027")
        compose.onNodeWithText("150").assertExists()
        click("Usar pronto")
        click("Guardar alimento")
        waitFor("Vaso de yogur con plátano y avena")
        click("Ver receta")
        click("Empezar a cocinar")
        click("3 min")
        click("Detener temporizador")
        repeat(2) { click("Siguiente paso") }
        click("He cocinado")
        click("Guardar preparación")
        waitFor("Mi cocina")
        waitFor("25 g · Nevera")
        click("Hoy")
        waitFor("Tortilla de tomate y queso")
    }

    @Test fun failedLookupLeavesBarcodeAndDraftEditable() {
        showApp()
        click("Empezar mi cocina")
        waitFor("Hoy en casa")
        click("Añadir a mano")
        fill("Nombre", "Alimento manual")
        closeSoftKeyboard()
        click("Escanear código")
        click("Leer código desconocido")
        waitFor("Sin conexión. Puedes guardar el producto a mano.")
        compose.onNodeWithText("Código: 3017620422003").assertExists()
        compose.onNodeWithText("Alimento manual").assertExists()
        click("Guardar alimento")
        waitFor("Hoy en casa")
    }

    @Test fun unknownBarcodeCanBeLinkedAndRecognizedOnTheNextScanOffline() {
        showApp()
        click("Empezar mi cocina")
        compose.onNodeWithText("Escanear").assertIsDisplayed()
        click("Escanear")
        click("Leer código desconocido")
        click("Vincular con alimento")
        waitFor("Vincular al código 3017620422003")
        fill("Nombre, variedad o marca", "leche entera")
        closeSoftKeyboard()
        click("Leche entera")
        waitFor("Al guardar, este código quedará vinculado al producto en tu cocina.")
        click("500 ml")
        click("Guardar alimento")
        waitFor("Hoy en casa")
        click("Cocina")
        compose.onNodeWithText("Escanear").assertIsDisplayed()
        click("Escanear")
        click("Leer código desconocido")
        waitFor("Producto de tu cocina.")
        compose.onNodeWithText("Código: 3017620422003").assertExists()
        compose.onNode(hasText("Leche entera") and hasSetTextAction()).assertExists()
    }

    @Test fun weeklyPlanFillsShoppingAndPurchasedIngredientBecomesStock() {
        showApp()
        click("Probar cocina de ejemplo")
        waitFor("Tortilla de tomate y queso")
        click("Plan")
        click("Añadir almuerzo")
        click("Pasta con tomate")
        click("Guardar en el plan")
        waitFor("Cebolla · 110 g")
        click("Añadir faltantes a compra")
        waitFor("Lista de compra")
        compose.onAllNodesWithText("Pasta").assertCountEquals(1)
        waitFor("320 g")
        waitFor("Cebolla")
        click("Cebolla")
        click("Guardar en mi cocina")
        waitFor("110")
        click("Guardar alimento")
        waitFor("Lista de compra")
        compose.onNodeWithText("Cebolla").assertDoesNotExist()
        click("Cocina")
        waitFor("Cebolla")
        waitFor("110 g · Nevera")
    }

    @Test fun favoritesCanBeFoundFromTheRecipeCatalog() {
        showApp()
        click("Probar cocina de ejemplo")
        waitFor("Tortilla de tomate y queso")
        click("Ver receta")
        click("Guardar como favorita")
        waitFor("Quitar de favoritas")
        compose.onNodeWithContentDescription("Atrás").performClick()
        click("Recetas")
        click("Favoritas")
        waitFor("Tortilla de tomate y queso")
        compose.onNodeWithContentDescription("Favorita").assertExists()
    }

    @Test fun countriesAndRecipePhotoCreditsAreAvailableOffline() {
        showApp()
        click("Probar cocina de ejemplo")
        waitFor("Tortilla de tomate y queso")
        click("Recetas")
        click("Por país")
        fill("Buscar país o territorio", "Haiti")
        closeSoftKeyboard()
        click("Haití")
        waitFor("Sopa joumou haitiana")
        click("Sopa joumou haitiana")
        waitFor("Preparación")
        compose.onNodeWithContentDescription("Atrás").performClick()
        click("Haití")
        fill("Buscar país o territorio", "ecuador")
        closeSoftKeyboard()
        click("Ecuador")
        fill("Buscar receta", "Locro")
        closeSoftKeyboard()
        waitFor("Locro de papa")
        click("Locro de papa")
        waitFor("Consejo de cocina")
        compose.onNodeWithContentDescription("Atrás").performClick()
        compose.onNodeWithContentDescription("Opciones de cocina").performClick()
        click("Fotos y licencias")
        waitFor("Vero Lova")
        compose.onNodeWithText("Licencia de los iconos Lucide").assertExists()
    }

    @Test fun productPickerAndShelfKeepTheChosenQuantityAndLocation() {
        showApp()
        click("Empezar mi cocina")
        waitFor("Hoy en casa")
        click("Añadir a mano")
        click("Elegir producto del catálogo")
        waitFor("112 alimentos en el catálogo local")
        fill("Nombre, variedad o marca", "frejol")
        closeSoftKeyboard()
        compose.onNode(hasText("Fréjol seco") and hasClickAction()).performClick()
        click("500 g")
        click("Guardar alimento")
        waitFor("Hoy en casa")
        click("Cocina")
        click("Despensa")
        waitFor("500 g · Despensa")
        click("Fréjol seco")
        waitFor("Despensa · 500 g")
    }

    @Test fun agendaLinksAnUpcomingLotToRecipesAndSeparatesPastDates() {
        showApp()
        click("Probar cocina de ejemplo")
        click("Tomate")
        waitFor("Fecha de etiqueta: 8 de diciembre de 2026 · Consumo preferente")
        compose.onNodeWithContentDescription("Atrás").performClick()
        click("Usar primero")
        waitFor("En 1 a 3 días")
        waitFor("Consumo preferente · en 2 días")
        click("Cocinar con Tomate")
        waitFor("Tortilla de tomate y queso")
        compose.onNodeWithContentDescription("Atrás").performClick()
        click("Por revisar")
        waitFor("Leche")
        compose.onNodeWithText("Cocinar con Leche").assertDoesNotExist()
    }

    @Test fun saveAndAddKeepsTheLocationAndClearsThePreviousLot() {
        showApp()
        click("Empezar mi cocina")
        click("Añadir a mano")
        click("Elegir producto del catálogo")
        fill("Nombre, variedad o marca", "pasta seca")
        closeSoftKeyboard()
        click("Pasta seca")
        click("500 g")
        fill("Fecha de etiqueta (DD/MM/AAAA)", "30/12/2026")
        closeSoftKeyboard()
        click("Guardar y añadir otro")
        waitFor("Pasta seca guardado.")
        compose.onNodeWithText("30/12/2026").assertDoesNotExist()
        fill("Nombre", "Sal de prueba")
        closeSoftKeyboard()
        click("250 g")
        click("Guardar alimento")
        click("Cocina")
        click("Despensa")
        waitFor("500 g · Despensa")
        waitFor("250 g · Despensa")
    }

    @Test fun savedProductRestoresItsPackageAndCanBeMovedAfterChoosingADate() {
        runBlocking {
            repository.open(HOME_KITCHEN)
            repository.save(HOME_KITCHEN, LotInput("Café de Loja", barcode = "7860000000003",
                quantity = 0.toBigDecimal(), packageSize = PackageSize("250", Measure.G)))
            repeat(9) { repository.save(HOME_KITCHEN, LotInput("Producto $it", quantity = 0.toBigDecimal())) }
        }
        showApp(expected = "Hoy en casa")
        click("Añadir a mano")
        fill("Fecha de etiqueta (DD/MM/AAAA)", "30/12/2027")
        closeSoftKeyboard()
        click("Elegir en calendario")
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(espressoClick())
        click("Elegir producto del catálogo")
        click("Mis productos")
        fill("Nombre o código guardado", "7860000000003")
        closeSoftKeyboard()
        click("Café de Loja")
        waitFor("Código: 7860000000003")
        compose.onNode(hasText("250") and hasSetTextAction()).assertExists()
        compose.onNode(hasText("30/12/2027") and hasSetTextAction()).assertExists()
        click("Guardar alimento")
        click("Cocina")
        click("Café de Loja")
        click("Mover lote")
        click("Despensa")
        click("Confirmar traslado")
        waitFor("Despensa · 250 g")
        waitFor("Fecha de etiqueta: 30 de diciembre de 2027 · Tipo sin identificar")
    }

    private fun showApp(large: Boolean = false, expected: String = "Empezar mi cocina") {
        compose.setContent {
            AprovechaTheme {
                if (large) {
                    DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 560.dp))) {
                        DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(1.6f)) {
                            AprovechaApp(vm, book)
                        }
                    }
                } else {
                    AprovechaApp(vm, book) { mode, _, code, text, back ->
                        Page {
                            if (mode == ScanMode.BARCODE) {
                                Primary("Leer código de prueba") { code(DEMO_YOGURT_BARCODE) }
                                Primary("Leer código desconocido") { code("3017620422003") }
                            } else {
                                Primary("Leer texto de prueba") { text(listOf(TextLine("CAD 05/06/2027"))) }
                            }
                            Secondary("Volver del escáner", onClick = back)
                        }
                    }
                }
            }
        }
        waitFor(expected)
    }

    private fun waitFor(text: String) {
        try {
            compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("No se encontró '$text' en:\n${compose.onRoot().printToString()}", timeout)
        }
    }

    private fun click(text: String) {
        waitFor(text)
        val control = compose.onNode(hasText(text) and hasClickAction())
        if (!control.isDisplayed()) control.performScrollTo()
        control.performClick()
    }

    private fun fill(label: String, value: String) {
        val field = compose.onNode(hasText(label) and hasSetTextAction())
        if (!field.isDisplayed()) field.performScrollTo()
        field.performTextInput(value)
    }
}
