package com.aprovecha.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aprovecha.app.domain.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Entity(
    tableName = "shopping",
    primaryKeys = ["kitchenId", "id"],
    foreignKeys = [ForeignKey(entity = KitchenRow::class, parentColumns = ["id"], childColumns = ["kitchenId"],
        onDelete = ForeignKey.CASCADE)],
)
data class ShoppingRow(
    val kitchenId: String,
    val id: String,
    val name: String,
    val ingredientId: String?,
    val quantity: String?,
    val unit: Measure,
    val checked: Boolean,
) {
    val amount get() = quantity?.toBigDecimal()
}

@Entity(
    tableName = "meal_plan",
    primaryKeys = ["kitchenId", "day", "slot"],
    foreignKeys = [ForeignKey(entity = KitchenRow::class, parentColumns = ["id"], childColumns = ["kitchenId"],
        onDelete = ForeignKey.CASCADE)],
)
data class MealRow(
    val kitchenId: String,
    val day: String,
    val slot: MealSlot,
    val recipeId: String,
    val servings: Int,
    val cooked: Boolean,
) {
    fun asMeal() = PlannedMeal(MealKey(LocalDate.parse(day), slot), recipeId, servings, cooked)
}

@Entity(
    tableName = "favorites",
    primaryKeys = ["kitchenId", "recipeId"],
    foreignKeys = [ForeignKey(entity = KitchenRow::class, parentColumns = ["id"], childColumns = ["kitchenId"],
        onDelete = ForeignKey.CASCADE)],
)
data class FavoriteRow(val kitchenId: String, val recipeId: String)

data class ActivityEntry(
    val confirmationId: String,
    val recipeId: String?,
    val kind: Movement,
    val createdAt: Long,
    val lotCount: Int,
    val foodName: String?,
)

data class KitchenExtras(
    val shopping: List<ShoppingRow> = emptyList(),
    val meals: List<PlannedMeal> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val history: List<ActivityEntry> = emptyList(),
)

@Dao
interface PlanningDao {
    @Query("SELECT * FROM shopping WHERE kitchenId = :kitchen ORDER BY checked, name COLLATE NOCASE, id")
    fun shopping(kitchen: String): Flow<List<ShoppingRow>>

    @Query("SELECT * FROM shopping WHERE kitchenId = :kitchen AND id = :id")
    suspend fun shoppingItem(kitchen: String, id: String): ShoppingRow?

    @Query("SELECT * FROM shopping WHERE kitchenId = :kitchen AND ingredientId = :ingredient")
    suspend fun shoppingFor(kitchen: String, ingredient: String): List<ShoppingRow>

    @Upsert suspend fun put(item: ShoppingRow)

    @Query("UPDATE shopping SET checked = :checked WHERE kitchenId = :kitchen AND id = :id")
    suspend fun check(kitchen: String, id: String, checked: Boolean)

    @Query("DELETE FROM shopping WHERE kitchenId = :kitchen AND id = :id")
    suspend fun remove(kitchen: String, id: String)

    @Query("SELECT * FROM meal_plan WHERE kitchenId = :kitchen ORDER BY day, slot")
    fun meals(kitchen: String): Flow<List<MealRow>>

    @Upsert suspend fun putMeal(meal: MealRow)

    @Query("DELETE FROM meal_plan WHERE kitchenId = :kitchen AND day = :day AND slot = :slot")
    suspend fun dropMeal(kitchen: String, day: String, slot: MealSlot)

    @Query("""
        UPDATE meal_plan SET cooked = 1
        WHERE kitchenId = :kitchen AND day = :day AND slot = :slot AND recipeId = :recipe AND cooked = 0
    """)
    suspend fun finishMeal(kitchen: String, day: String, slot: MealSlot, recipe: String): Int

    @Query("SELECT recipeId FROM favorites WHERE kitchenId = :kitchen ORDER BY recipeId")
    fun favorites(kitchen: String): Flow<List<String>>

    @Upsert suspend fun favorite(item: FavoriteRow)

    @Query("DELETE FROM favorites WHERE kitchenId = :kitchen AND recipeId = :recipe")
    suspend fun unfavorite(kitchen: String, recipe: String)

    @Query("""
        SELECT p.confirmationId, p.recipeId, p.kind, p.createdAt,
            COUNT(m.lotId) AS lotCount, MIN(products.name) AS foodName
        FROM preparations AS p
        LEFT JOIN movements AS m ON m.kitchenId = p.kitchenId AND m.confirmationId = p.confirmationId
        LEFT JOIN lots ON lots.id = m.lotId
        LEFT JOIN products ON products.id = lots.productId AND products.kitchenId = p.kitchenId
        WHERE p.kitchenId = :kitchen
        GROUP BY p.kitchenId, p.confirmationId ORDER BY p.createdAt DESC, p.confirmationId DESC LIMIT 50
    """)
    fun history(kitchen: String): Flow<List<ActivityEntry>>
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS shopping (
                kitchenId TEXT NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, ingredientId TEXT,
                quantity TEXT, unit TEXT NOT NULL, checked INTEGER NOT NULL,
                PRIMARY KEY (kitchenId, id), FOREIGN KEY (kitchenId) REFERENCES kitchens(id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS meal_plan (
                kitchenId TEXT NOT NULL, day TEXT NOT NULL, slot TEXT NOT NULL, recipeId TEXT NOT NULL,
                servings INTEGER NOT NULL, cooked INTEGER NOT NULL, PRIMARY KEY (kitchenId, day, slot),
                FOREIGN KEY (kitchenId) REFERENCES kitchens(id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS favorites (
                kitchenId TEXT NOT NULL, recipeId TEXT NOT NULL, PRIMARY KEY (kitchenId, recipeId),
                FOREIGN KEY (kitchenId) REFERENCES kitchens(id) ON DELETE CASCADE
            )
        """.trimIndent())
    }
}
