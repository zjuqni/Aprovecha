package com.aprovecha.app.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import java.time.LocalDate

@Composable
internal fun LabelCalendarButton(date: LocalDate?, enabled: Boolean = true, choose: (LocalDate) -> Unit) {
    val context = LocalContext.current
    TextButton({
        val initial = date ?: LocalDate.now()
        DatePickerDialog(context, { _, year, month, day ->
            choose(LocalDate.of(year, month + 1, day))
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
    }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
        AppIcon(R.drawable.ic_calendar_days, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Elegir en calendario")
    }
}
