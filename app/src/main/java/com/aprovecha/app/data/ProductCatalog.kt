package com.aprovecha.app.data

import com.aprovecha.app.domain.PackageSize
import com.aprovecha.app.domain.barcodeText
import com.aprovecha.app.domain.equivalentTradeCodes
import com.aprovecha.app.domain.packageSize
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class ProductSource { OPEN_FOOD_FACTS, REGIONAL_INDEX, USDA_INDEX }

data class ProductSuggestion(
    val name: String?,
    val brand: String?,
    val local: ProductRow? = null,
    val code: String? = null,
    val photo: String? = null,
    val size: PackageSize? = null,
    val source: ProductSource = ProductSource.OPEN_FOOD_FACTS,
)

sealed interface ProductSearch {
    data class Found(val products: List<ProductSuggestion>) : ProductSearch
    data object Offline : ProductSearch
    data object Unavailable : ProductSearch
    data object Limited : ProductSearch
}

private const val FIELDS = "code,product_name,product_name_es,brands,quantity,product_quantity,product_quantity_unit,image_front_small_url,selected_images"


sealed interface LookupResult {
    data class Found(val suggestion: ProductSuggestion) : LookupResult
    data class Partial(val suggestion: ProductSuggestion) : LookupResult
    data object Missing : LookupResult
    data object Offline : LookupResult
    data object Temporary : LookupResult
    data object Limited : LookupResult
}

fun interface ProductCatalog {
    suspend fun lookup(barcode: String): LookupResult
    suspend fun search(query: String, inEcuador: Boolean = false): ProductSearch = ProductSearch.Unavailable
}

class OpenFoodFacts(
    private val online: () -> Boolean,
    private val endpoint: HttpUrl = "https://world.openfoodfacts.org/api/v3/product/".toHttpUrl(),
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS)
        .followSslRedirects(false).retryOnConnectionFailure(false).build(),
    private val userAgent: String = "Aprovecha/1.0.0 (Android; com.aprovecha.app)",
    private val searchEndpoint: HttpUrl = "https://world.openfoodfacts.org/cgi/search.pl".toHttpUrl(),
) : ProductCatalog {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    override suspend fun lookup(barcode: String): LookupResult {
        val result = lookupExact(barcode)
        if (result != LookupResult.Missing || !barcode.startsWith('0')) return result
        val preferredLength = if (barcode.length == 14) 13 else 12
        val alternatives = equivalentTradeCodes(barcode).filterNot { it == barcode }
        val alternate = alternatives.firstOrNull { it.length == 8 }
            ?: alternatives.firstOrNull { it.length == preferredLength }
        return alternate?.let { lookupExact(it) } ?: result
    }

    private suspend fun lookupExact(barcode: String): LookupResult {
        val url = endpoint.newBuilder().addPathSegment(barcode)
            .addQueryParameter("fields", FIELDS).addQueryParameter("lc", "es").build()
        return request(url, LookupResult.Offline, LookupResult.Temporary) { response ->
            when (response.code) {
                404 -> LookupResult.Missing
                429 -> LookupResult.Limited
                200 -> decode(response.body?.string().orEmpty())
                else -> LookupResult.Temporary
            }
        }
    }

    override suspend fun search(query: String, inEcuador: Boolean): ProductSearch {
        val url = searchEndpoint.newBuilder().addQueryParameter("search_terms", query)
            .addQueryParameter("search_simple", "1").addQueryParameter("action", "process")
            .addQueryParameter("json", "1").addQueryParameter("page_size", "20")
            .addQueryParameter("fields", FIELDS).addQueryParameter("lc", "es")
            .apply {
                if (inEcuador) {
                    addQueryParameter("tagtype_0", "countries")
                    addQueryParameter("tag_contains_0", "contains")
                    addQueryParameter("tag_0", "ecuador")
                }
            }.build()
        return request(url, ProductSearch.Offline, ProductSearch.Unavailable) { response ->
            when (response.code) {
                429 -> ProductSearch.Limited
                200 -> ProductSearch.Found(json.decodeFromString<SearchEnvelope>(response.body?.string().orEmpty())
                    .products.map(::suggestion).filter { it.name != null && it.code != null }.distinctBy { it.code })
                else -> ProductSearch.Unavailable
            }
        }
    }

    private suspend fun <T> request(url: HttpUrl, offline: T, unavailable: T, decode: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            if (!online()) {
                continuation.resume(offline)
                return@suspendCancellableCoroutine
            }
            val call = client.newCall(Request.Builder().url(url).header("User-Agent", userAgent).build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resume(if (e is UnknownHostException || !online()) offline else unavailable)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use {
                        try {
                            decode(it)
                        } catch (_: SerializationException) {
                            unavailable
                        } catch (_: IOException) {
                            if (!online()) offline else unavailable
                        }
                    }
                    continuation.resume(result)
                }
            })
        }

    private fun decode(body: String): LookupResult {
        val response = json.decodeFromString<Envelope>(body)
        if (response.result?.id == "product_not_found") return LookupResult.Missing
        val item = response.product ?: return LookupResult.Temporary
        val product = suggestion(item)
        return if (product.name == null || product.brand == null) LookupResult.Partial(product)
        else LookupResult.Found(product)
    }

    private fun suggestion(item: Product): ProductSuggestion {
        val fronts = item.selected?.front?.small.orEmpty()
        val photo = sequenceOf(fronts["es"], item.front, fronts.values.firstOrNull()).firstNotNullOfOrNull { raw ->
            raw?.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host == "images.openfoodfacts.org" }?.toString()
        }
        val net = item.quantity?.contentOrNull
        val unit = item.quantityUnit?.contentOrNull
        return ProductSuggestion(
            item.spanish?.trim()?.takeIf(String::isNotEmpty) ?: item.name?.trim()?.takeIf(String::isNotEmpty),
            item.brands?.trim()?.takeIf(String::isNotEmpty),
            code = item.code?.contentOrNull?.let(::barcodeText),
            photo = photo,
            size = packageSize(item.packaging) ?: if (net != null && unit != null) packageSize("$net $unit") else null,
        )
    }

    @Serializable private data class SearchEnvelope(val products: List<Product> = emptyList())
    @Serializable private data class SelectedImages(val front: ImageSizes? = null)
    @Serializable private data class ImageSizes(val small: Map<String, String> = emptyMap())

    @Serializable
    private data class Envelope(val product: Product? = null, val result: Result? = null)

    @Serializable
    private data class Result(val id: String? = null)

    @Serializable
    private data class Product(
        @SerialName("product_name") val name: String? = null,
        @SerialName("product_name_es") val spanish: String? = null,
        val brands: String? = null,
        val code: JsonPrimitive? = null,
        @SerialName("quantity") val packaging: String? = null,
        @SerialName("product_quantity") val quantity: JsonPrimitive? = null,
        @SerialName("product_quantity_unit") val quantityUnit: JsonPrimitive? = null,
        @SerialName("image_front_small_url") val front: String? = null,
        @SerialName("selected_images") val selected: SelectedImages? = null,
    )
}
