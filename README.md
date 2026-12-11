# Aprovecha

**Cocina con lo que ya tienes.**

Aprovecha es una app nativa de Android para llevar el inventario de tu nevera, despensa y congelador. Registra lo que compraste, revisa qué conviene usar primero y encuentra recetas según los ingredientes que tienes en casa.

<p>
  <img src="docs/aprovecha-v2.5.0.webp" alt="Inicio de Aprovecha con alimentos próximos a vencer y opciones para escanear o añadir a mano" width="250">
  <img src="docs/aprovecha-v2.6.0.webp" alt="Galería de recetas de Latinoamérica con fotografías y filtro por país" width="250">
</p>

**[Descargar Aprovecha 2.6.0 para Android](https://github.com/zjuqni/Aprovecha/releases/download/v2.6.0/Aprovecha-2.6.0-ALPHA.apk)**

## Qué puedes hacer

| En la app | Para qué sirve |
| --- | --- |
| **Hoy** | Revisa los lotes que conviene usar primero y configura recordatorios de vencimiento. |
| **Cocina** | Guarda productos por ubicación, cantidad y fecha. Escanea el código de barras o añade un alimento a mano. |
| **Recetas** | Explora 56 recetas, filtra por país o territorio y ajusta las raciones. La app comprueba qué ingredientes tienes y cuáles faltan. |
| **Plan y Compra** | Organiza las comidas de la semana, añade los ingredientes faltantes a la lista y pasa lo comprado al inventario. |

La cocina de ejemplo se abre desde la primera pantalla y permite probar el recorrido con datos de demostración. [Ver la demo de escaneo](docs/DEMO.md)

## Compilar y probar

La versión actual es **2.6.0**. El proyecto usa Kotlin y Jetpack Compose, Room para los datos locales y CameraX con ML Kit para los escáneres. Se puede instalar en dispositivos con Android 8.0 (API 26) o posterior.

1. Abre el proyecto en Android Studio con soporte para Android Gradle Plugin 9.3.
2. Instala **Android SDK Platform 37**, **Build Tools 36.0.0** y **Platform Tools** desde SDK Manager. Usa un **JDK 17 o posterior** para Gradle. [Compatibilidad de AGP 9.3](https://developer.android.com/build/releases/agp-9-3-0-release-notes#compatibility)
3. Ejecuta estos comandos desde la raíz del proyecto. En Windows, usa `gradlew.bat`.

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Con un emulador o dispositivo conectado, ejecuta `./gradlew :app:connectedDebugAndroidTest` para probar el recetario, el inventario y los escáneres.

## Datos y privacidad

El inventario, las fotos que adjuntas y el plan se guardan en el dispositivo. La cámara reconoce códigos de barras y texto localmente. El recetario y los índices incluidos también se pueden consultar sin conexión.

Cuando la app consulta Open Food Facts, envía el código de barras o el texto de la búsqueda para recuperar una ficha. Los índices incluidos contienen **227.682 códigos únicos** de Open Food Facts y USDA FoodData Central. [Cobertura, fuentes y generación de los índices](docs/V2.3.0.md)

## Créditos

Las fotos, los datos, los iconos y la tipografía conservan las licencias de sus respectivas fuentes. La app muestra estos créditos en **Opciones de cocina → Fotos y licencias**.

- [Fotografías del recetario](app/src/main/assets/licenses/food_photos.json) y [del catálogo de productos](app/src/main/assets/licenses/product_photos.json)
- [Fuentes y licencias de los índices de códigos de barras](app/src/main/assets/licenses/barcode-catalogs.txt)
- [Licencia de los iconos Lucide](app/src/main/assets/licenses/lucide.txt) y [de la tipografía Fraunces](app/src/main/assets/licenses/fraunces.txt)
