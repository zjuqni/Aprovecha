package com.aprovecha.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.aprovecha.app.R
import com.aprovecha.app.domain.Recipe
import com.aprovecha.app.domain.RecipeCategory

private data class FoodPhoto(@param:DrawableRes val large: Int, @param:DrawableRes val small: Int = large)

private val recipePhotos = mapOf(
    "tortilla" to FoodPhoto(R.drawable.foto_tortilla, R.drawable.mini_tortilla),
    "yogur" to FoodPhoto(R.drawable.foto_yogur, R.drawable.mini_yogur),
    "pasta" to FoodPhoto(R.drawable.foto_pasta, R.drawable.mini_pasta),
    "arroz" to FoodPhoto(R.drawable.foto_arroz, R.drawable.mini_arroz),
    "pan-tomate" to FoodPhoto(R.drawable.foto_pan_tomate, R.drawable.mini_pan_tomate),
    "manzana-avena" to FoodPhoto(R.drawable.foto_manzana_avena, R.drawable.mini_manzana_avena),
    "atun-maiz" to FoodPhoto(R.drawable.foto_atun_maiz, R.drawable.mini_atun_maiz),
    "lenteja-tomate" to FoodPhoto(R.drawable.foto_lenteja_tomate, R.drawable.mini_lenteja_tomate),
    "batido-platano" to FoodPhoto(R.drawable.foto_batido_platano, R.drawable.mini_batido_platano),
    "arepa-huevo" to FoodPhoto(R.drawable.foto_arepa_huevo, R.drawable.mini_arepa_huevo),
    "tortitas-avena" to FoodPhoto(R.drawable.foto_tortitas_avena, R.drawable.mini_tortitas_avena),
    "tostada-aguacate" to FoodPhoto(R.drawable.foto_tostada_aguacate, R.drawable.mini_tostada_aguacate),
    "locro-papa" to FoodPhoto(R.drawable.foto_locro_papa, R.drawable.mini_locro_papa),
    "mote-pillo" to FoodPhoto(R.drawable.foto_mote_pillo, R.drawable.mini_mote_pillo),
    "bolon-verde" to FoodPhoto(R.drawable.foto_bolon_verde, R.drawable.mini_bolon_verde),
    "ensalada-remolacha" to FoodPhoto(R.drawable.foto_ensalada_remolacha, R.drawable.mini_ensalada_remolacha),
    "arroz-leche" to FoodPhoto(R.drawable.foto_arroz_leche, R.drawable.mini_arroz_leche),
    "llapingachos" to FoodPhoto(R.drawable.foto_llapingachos, R.drawable.mini_llapingachos),
    "choripan" to FoodPhoto(R.drawable.foto_choripan),
    "silpancho" to FoodPhoto(R.drawable.foto_silpancho),
    "pao-de-queijo" to FoodPhoto(R.drawable.foto_pao_de_queijo),
    "pastel-de-choclo" to FoodPhoto(R.drawable.foto_pastel_de_choclo),
    "ajiaco-bogotano" to FoodPhoto(R.drawable.foto_ajiaco_bogotano),
    "gallo-pinto-cr" to FoodPhoto(R.drawable.foto_gallo_pinto_cr),
    "ropa-vieja" to FoodPhoto(R.drawable.foto_ropa_vieja),
    "mangu" to FoodPhoto(R.drawable.foto_mangu),
    "encebollado" to FoodPhoto(R.drawable.foto_encebollado),
    "pupusas" to FoodPhoto(R.drawable.foto_pupusas),
    "pepian" to FoodPhoto(R.drawable.foto_pepian),
    "soup-joumou" to FoodPhoto(R.drawable.foto_soup_joumou),
    "baleadas" to FoodPhoto(R.drawable.foto_baleadas),
    "chilaquiles" to FoodPhoto(R.drawable.foto_chilaquiles),
    "vigoron-ni" to FoodPhoto(R.drawable.foto_vigoron_ni),
    "arroz-con-coco-pa" to FoodPhoto(R.drawable.foto_arroz_con_coco_pa),
    "sopa-paraguaya" to FoodPhoto(R.drawable.foto_sopa_paraguaya),
    "lomo-saltado" to FoodPhoto(R.drawable.foto_lomo_saltado),
    "chivito" to FoodPhoto(R.drawable.foto_chivito),
    "cachapas" to FoodPhoto(R.drawable.foto_cachapas),
    "fry-jacks" to FoodPhoto(R.drawable.foto_fry_jacks),
    "pepperpot-guyana" to FoodPhoto(R.drawable.foto_pepperpot_guyana),
    "pom-surinam" to FoodPhoto(R.drawable.foto_pom_surinam),
    "arroz-con-gandules" to FoodPhoto(R.drawable.foto_arroz_con_gandules),
)

@Composable
internal fun RecipePhoto(recipe: Recipe, modifier: Modifier = Modifier, thumbnail: Boolean = false) {
    val photo = recipePhotos[recipe.id]
    val asset = when {
        photo != null -> if (thumbnail) photo.small else photo.large
        else -> when (recipe.category) {
            RecipeCategory.BREAKFAST -> R.drawable.art_desayuno
            RecipeCategory.MAIN -> R.drawable.art_cocina
            RecipeCategory.SIDES -> R.drawable.art_ensalada
            RecipeCategory.DESSERT -> R.drawable.art_postre
        }
    }
    Image(painterResource(asset), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}
