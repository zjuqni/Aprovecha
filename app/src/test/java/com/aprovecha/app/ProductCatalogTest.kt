package com.aprovecha.app

import com.aprovecha.app.data.*
import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.PackageSize
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ProductCatalogTest {
    @Test fun triesTheRetailFormWhenTheServerDoesNotHaveThePaddedForm() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setBody("""{"product":{"product_name":"Producto","brands":"Marca"}}"""))
            val api = OpenFoodFacts({ true }, server.url("/api/v3/product/"))
            val result = api.lookup("00036000291452") as LookupResult.Found
            assertEquals("Producto", result.suggestion.name)
            assertTrue(server.takeRequest().path.orEmpty().contains("/00036000291452?"))
            assertTrue(server.takeRequest().path.orEmpty().contains("/0036000291452?"))
        }
    }

    @Test fun looksUpExactCodeAndDecodesLocalizedName() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"product":{"product_name":"Yogurt","product_name_es":"Yogur","brands":"Marca","quantity":"6 × 125 g","image_front_small_url":"https://images.openfoodfacts.org/image.jpg"},"result":{"id":"product_found"}}"""))
            val client = OpenFoodFacts({ true }, server.url("/api/v3/product/"))
            val result = client.lookup("0012345678905") as LookupResult.Found
            assertEquals("Yogur", result.suggestion.name)
            assertEquals("Marca", result.suggestion.brand)
            assertEquals(PackageSize("750", Measure.G), result.suggestion.size)
            assertEquals("https://images.openfoodfacts.org/image.jpg", result.suggestion.photo)
            val request = server.takeRequest()
            assertEquals("/api/v3/product/0012345678905", request.requestUrl?.encodedPath)
            assertTrue(request.requestUrl?.queryParameter("fields")?.split(",").orEmpty()
                .containsAll(listOf("product_name_es", "quantity", "product_quantity", "image_front_small_url")))
            assertTrue(request.getHeader("User-Agent")?.startsWith("Aprovecha/1.0.0") == true)
        }
    }

    @Test fun distinguishesMissingPartialTemporaryAndLimited() = runTest {
        MockWebServer().use { server ->
            val client = OpenFoodFacts({ true }, server.url("/api/v3/product/"))
            listOf(404 to LookupResult.Missing, 429 to LookupResult.Limited, 503 to LookupResult.Temporary).forEach { (code, result) ->
                server.enqueue(MockResponse().setResponseCode(code))
                assertEquals(result, client.lookup("12345678"))
            }
            server.enqueue(MockResponse().setBody("""{"product":{"brands":"Marca"}}"""))
            assertEquals(LookupResult.Partial(ProductSuggestion(null, "Marca")), client.lookup("12345678"))
            server.enqueue(MockResponse().setBody("unreadable"))
            assertEquals(LookupResult.Temporary, client.lookup("12345678"))
        }
    }

    @Test fun searchKeepsUniqueProductsAndDecodesNetVolume() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"products":[
                {"code":"3017620422003","product_name":"Leche","product_quantity":1.5,"product_quantity_unit":"l",
                "image_front_small_url":"https://other.example/image.jpg"},
                {"code":"3017620422003","product_name":"Leche"},
                {"code":"0000000000001"}
            ]}"""))
            val result = OpenFoodFacts({ true }, searchEndpoint = server.url("/cgi/search.pl")).search("leche y café", inEcuador = true)
                as ProductSearch.Found
            assertEquals("3017620422003", result.products.single().code)
            assertEquals(PackageSize("1.5", Measure.L), result.products.single().size)
            assertNull(result.products.single().photo)
            val url = server.takeRequest().requestUrl
            assertEquals("leche y café", url?.queryParameter("search_terms"))
            assertEquals("ecuador", url?.queryParameter("tag_0"))
        }
    }

    @Test fun offlineDoesNotRequestTheCatalog() = runTest {
        MockWebServer().use { server ->
            val client = OpenFoodFacts({ false }, server.url("/api/v3/product/"))
            assertEquals(LookupResult.Offline, client.lookup("12345678"))
            assertEquals(0, server.requestCount)
        }
    }
}
