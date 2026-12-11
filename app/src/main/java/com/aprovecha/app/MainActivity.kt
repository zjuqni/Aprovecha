package com.aprovecha.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aprovecha.app.notifications.OPEN_KITCHEN_AGENDA
import com.aprovecha.app.ui.AprovechaApp
import com.aprovecha.app.ui.AprovechaTheme
import com.aprovecha.app.ui.KitchenViewModel

class MainActivity : ComponentActivity() {
    private var openAgenda by mutableStateOf(false)

    private val kitchen: KitchenViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = application as AprovechaApplication
                KitchenViewModel(app.repository, createSavedStateHandle(), app.catalog, app.recipes, groceries = app.groceries)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openAgenda = savedInstanceState?.getBoolean(OPEN_KITCHEN_AGENDA) == true
        acceptAgendaRequest(intent)
        val app = application as AprovechaApplication
        app.expiryReminders.ensureScheduled()
        setContent {
            AprovechaTheme {
                AprovechaApp(kitchen, app.recipes, app.expiryReminders, openAgenda, { openAgenda = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acceptAgendaRequest(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(OPEN_KITCHEN_AGENDA, openAgenda)
    }

    private fun acceptAgendaRequest(intent: Intent) {
        if (intent.getBooleanExtra(OPEN_KITCHEN_AGENDA, false)) {
            openAgenda = true
            intent.removeExtra(OPEN_KITCHEN_AGENDA)
        }
    }
}
