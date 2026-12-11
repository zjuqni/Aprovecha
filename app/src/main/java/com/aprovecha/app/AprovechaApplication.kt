package com.aprovecha.app

import android.app.Application
import android.net.ConnectivityManager
import androidx.room.Room
import com.aprovecha.app.data.BundledBarcodeCatalog
import com.aprovecha.app.data.ProductCatalog
import com.aprovecha.app.data.KitchenDatabase
import com.aprovecha.app.data.KitchenRepository
import com.aprovecha.app.data.MIGRATION_1_2
import com.aprovecha.app.data.MIGRATION_2_3
import com.aprovecha.app.data.OpenFoodFacts
import com.aprovecha.app.domain.RecipeBook
import com.aprovecha.app.domain.Grocery
import com.aprovecha.app.notifications.ExpiryReminders
import kotlinx.serialization.json.Json

class AprovechaApplication : Application() {
    val expiryReminders by lazy { ExpiryReminders(this) }

    val catalog: ProductCatalog by lazy {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        BundledBarcodeCatalog(
            online = OpenFoodFacts(
                online = { connectivity.activeNetwork != null },
                userAgent = "Aprovecha/${BuildConfig.VERSION_NAME} (${BuildConfig.OPEN_FOOD_FACTS_CONTACT})",
            ),
            assets = { assets.open(it) },
        )
    }
    val recipes by lazy {
        assets.open("recipes.json").bufferedReader().use { Json.decodeFromString<RecipeBook>(it.readText()) }
    }
    val groceries by lazy {
        assets.open("products.json").bufferedReader().use { Json.decodeFromString<List<Grocery>>(it.readText()) }
    }
    val repository by lazy {
        KitchenRepository(Room.databaseBuilder(this, KitchenDatabase::class.java, "aprovecha.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build())
    }
}
