package com.aprovecha.app

import com.aprovecha.app.data.*
import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.PackageSize
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.util.zip.GZIPOutputStream

class BundledBarcodeCatalogTest {
    @Test fun aRegionalCodeWorksWithoutContactingTheOnlineProvider() = runTest {
        val catalog = BundledBarcodeCatalog(ProductCatalog { error("El servicio en línea no debería consultarse") }) { path ->
            testIndex(path, "regional/3.tsv.gzip", "03017620422003\tCrema de avellana\tMarca\t400 g\t")
        }

        val result = catalog.lookup("3017620422003") as LookupResult.Found
        assertEquals(ProductSource.REGIONAL_INDEX, result.suggestion.source)
        assertEquals(PackageSize("400", Measure.G), result.suggestion.size)
    }

    @Test fun aUsdaCodeSurvivesAnOfflineLookupAndUsesAnEquivalentUpc() = runTest {
        val catalog = BundledBarcodeCatalog(ProductCatalog { LookupResult.Offline }) { path ->
            testIndex(path, "usda/2.tsv.gzip", "00036000291452\tProducto UPC\tMarca\t\t")
        }

        val result = catalog.lookup("0036000291452") as LookupResult.Found
        assertEquals(ProductSource.USDA_INDEX, result.suggestion.source)
        assertEquals("Producto UPC", result.suggestion.name)
        assertEquals(LookupResult.Offline, catalog.lookup("3017620422003"))
    }

    @Test fun anOnlineMatchKeepsItsDetailsWhenThereIsNoRegionalMatch() = runTest {
        val item = ProductSuggestion("Producto", "Marca", photo = "https://images.openfoodfacts.org/front.jpg")
        val catalog = BundledBarcodeCatalog(ProductCatalog { LookupResult.Found(item) }) {
            throw FileNotFoundException(it)
        }
        assertEquals(LookupResult.Found(item), catalog.lookup("3017620422003"))
    }

    private fun testIndex(path: String, partition: String, line: String): ByteArrayInputStream {
        if (path != "barcodes/$partition") throw FileNotFoundException(path)
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { it.write("$line\n".toByteArray(Charsets.UTF_8)) }
        return ByteArrayInputStream(compressed.toByteArray())
    }
}
