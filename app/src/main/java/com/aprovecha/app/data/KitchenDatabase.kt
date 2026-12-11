package com.aprovecha.app.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aprovecha.app.domain.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Entity(tableName = "kitchens")
data class KitchenRow(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "active_kitchen")
data class ActiveKitchenRow(@PrimaryKey val slot: Int = 1, val kitchenId: String)

@Entity(
    tableName = "products",
    foreignKeys = [ForeignKey(entity = KitchenRow::class, parentColumns = ["id"], childColumns = ["kitchenId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["kitchenId", "barcode"], unique = true)],
)
data class ProductRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kitchenId: String,
    val name: String,
    val ingredientId: String?,
    val barcode: String?,
    val lastUnit: Measure,
    val updatedAt: Long,
    val photo: String? = null,
    val packageAmount: String? = null,
    val packageUnit: Measure? = null,
) {
    val packageSize get() = packageAmount?.let { amount -> packageUnit?.let { PackageSize(amount, it) } }
}

@Entity(
    tableName = "lots",
    foreignKeys = [ForeignKey(entity = ProductRow::class, parentColumns = ["id"], childColumns = ["productId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("productId")],
)
data class LotRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val quantity: String?,
    val unit: Measure,
    val place: Place,
    val labelDate: String?,
    val dateType: LabelType,
    val useSoon: Boolean,
    val addedAt: Long,
)

@Entity(
    tableName = "preparations",
    primaryKeys = ["kitchenId", "confirmationId"],
    foreignKeys = [ForeignKey(entity = KitchenRow::class, parentColumns = ["id"], childColumns = ["kitchenId"], onDelete = ForeignKey.CASCADE)],
)
data class PreparationRow(
    val kitchenId: String,
    val confirmationId: String,
    val recipeId: String?,
    val kind: Movement,
    val createdAt: Long,
)

enum class Movement { COOKED, USED, FINISHED, DISCARDED }

@Entity(
    tableName = "movements",
    primaryKeys = ["kitchenId", "confirmationId", "lotId"],
    foreignKeys = [ForeignKey(entity = PreparationRow::class, parentColumns = ["kitchenId", "confirmationId"],
        childColumns = ["kitchenId", "confirmationId"], onDelete = ForeignKey.CASCADE)],
)
data class MovementRow(
    val kitchenId: String,
    val confirmationId: String,
    val lotId: Long,
    val quantity: String?,
    val unit: Measure,
)

data class StoredLot(
    @Embedded val row: LotRow,
    val name: String,
    val ingredientId: String?,
    val barcode: String?,
    val photo: String?,
    val packageAmount: String?,
    val packageUnit: Measure?,
) {
    fun domain() = Lot(row.id, row.productId, name, ingredientId, barcode, row.quantity?.toBigDecimal(),
        row.unit, row.place, row.labelDate?.let(LocalDate::parse), row.dateType, row.useSoon, row.addedAt, photo,
        packageAmount?.let { amount -> packageUnit?.let { PackageSize(amount, it) } })
}

private const val LOTS = """
    SELECT lots.*, products.name, products.ingredientId, products.barcode, products.photo, products.packageAmount, products.packageUnit
    FROM lots INNER JOIN products ON lots.productId = products.id
    WHERE products.kitchenId = :kitchen
"""

@Dao
interface KitchenDao {
    @Query("SELECT kitchenId FROM active_kitchen WHERE slot = 1")
    fun activeKitchen(): Flow<String?>

    @Upsert suspend fun select(kitchen: ActiveKitchenRow)

    @Query("SELECT * FROM kitchens WHERE id = :id")
    suspend fun kitchen(id: String): KitchenRow?

    @Insert suspend fun insertKitchen(kitchen: KitchenRow)

    @Query("DELETE FROM kitchens WHERE id = :id")
    suspend fun deleteKitchen(id: String)

    @Query(LOTS + " ORDER BY lots.id DESC")
    fun watchLots(kitchen: String): Flow<List<StoredLot>>

    @Query(LOTS + " AND lots.id = :id")
    suspend fun lot(kitchen: String, id: Long): StoredLot?

    @Query("""
        SELECT * FROM products WHERE kitchenId = :kitchen AND barcode IN (:codes)
        ORDER BY CASE WHEN barcode = :exact THEN 0 ELSE 1 END, updatedAt DESC, id DESC LIMIT 1
    """)
    suspend fun productByBarcode(kitchen: String, exact: String, codes: List<String>): ProductRow?

    @Query("SELECT * FROM products WHERE kitchenId = :kitchen AND id = :id")
    suspend fun product(kitchen: String, id: Long): ProductRow?

    @Query("SELECT * FROM products WHERE kitchenId = :kitchen ORDER BY updatedAt DESC, id DESC LIMIT 8")
    fun recent(kitchen: String): Flow<List<ProductRow>>

    @Query("""
        SELECT * FROM products
        WHERE kitchenId = :kitchen AND EXISTS (SELECT 1 FROM lots WHERE lots.productId = products.id)
        ORDER BY updatedAt DESC, id DESC
    """)
    fun savedProducts(kitchen: String): Flow<List<ProductRow>>

    @Insert suspend fun insertProduct(product: ProductRow): Long
    @Update suspend fun updateProduct(product: ProductRow)
    @Insert suspend fun insertLot(lot: LotRow): Long
    @Update suspend fun updateLot(lot: LotRow)
    @Insert suspend fun insertPreparation(row: PreparationRow)
    @Insert suspend fun insertMovements(rows: List<MovementRow>)

    @Query("SELECT EXISTS(SELECT 1 FROM preparations WHERE kitchenId = :kitchen AND confirmationId = :id)")
    suspend fun confirmed(kitchen: String, id: String): Boolean
}

@Database(
    entities = [KitchenRow::class, ActiveKitchenRow::class, ProductRow::class, LotRow::class,
        PreparationRow::class, MovementRow::class, ShoppingRow::class, MealRow::class, FavoriteRow::class],
    version = 3,
    exportSchema = true,
)
abstract class KitchenDatabase : RoomDatabase() {
    abstract fun kitchenDao(): KitchenDao
    abstract fun planningDao(): PlanningDao
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE products ADD COLUMN photo TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN packageAmount TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN packageUnit TEXT")
    }
}
