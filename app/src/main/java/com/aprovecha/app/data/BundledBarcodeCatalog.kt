package com.aprovecha.app.data

import com.aprovecha.app.domain.gtinKey
import com.aprovecha.app.domain.packageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal class BundledBarcodeCatalog(
    private val online: ProductCatalog,
    private val assets: (String) -> InputStream,
) : ProductCatalog {
    override suspend fun lookup(barcode: String): LookupResult {
        val key = gtinKey(barcode) ?: return online.lookup(barcode)
        match(key, barcode, ProductSource.REGIONAL_INDEX)?.let { return LookupResult.Found(it) }

        val remote = online.lookup(barcode)
        if (remote is LookupResult.Found || (remote is LookupResult.Partial && remote.suggestion.name != null)) {
            return remote
        }
        return match(key, barcode, ProductSource.USDA_INDEX)?.let { LookupResult.Found(it) } ?: remote
    }

    override suspend fun search(query: String, inEcuador: Boolean): ProductSearch = online.search(query, inEcuador)

    private suspend fun match(key: String, barcode: String, source: ProductSource): ProductSuggestion? =
        withContext(Dispatchers.IO) {
            val folder = when (source) {
                ProductSource.REGIONAL_INDEX -> "regional"
                ProductSource.USDA_INDEX -> "usda"
                ProductSource.OPEN_FOOD_FACTS -> error("El catálogo en línea no es un archivo local")
            }
            val record = try {
                assets("barcodes/$folder/${key.last()}.tsv.gzip").use { file ->
                    GZIPInputStream(file).bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.firstOrNull { it.startsWith("$key\t") }
                    }
                }
            } catch (_: IOException) {
                null
            }
            val fields = record?.split('\t', limit = 5) ?: return@withContext null
            if (fields.size != 5 || fields[1].isBlank()) return@withContext null
            ProductSuggestion(
                name = fields[1],
                brand = fields[2].takeIf(String::isNotBlank),
                code = barcode,
                size = packageSize(fields[3]),
                photo = fields[4].takeIf(String::isNotBlank),
                source = source,
            )
        }
}
