package com.slayereditor.app.ui.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Every third-party component of the app: its authors, license text and source code. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LicensesSheet(onDismiss: () -> Unit) {
    val colors = SlayerTheme.colors
    val context = LocalContext.current
    val noBrowser = stringResource(R.string.link_no_browser)
    var reading by remember { mutableStateOf<LicensedComponent?>(null) }

    FullScreenSheet(onDismiss = onDismiss, header = { SheetTitle(stringResource(R.string.licenses_title)) }) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(stringResource(R.string.licenses_intro), fontSize = 14.sp, lineHeight = 20.sp, color = colors.textSecondary)
            }
            items(licensedComponents) { component ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f)),
                ) {
                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)) {
                        Text(component.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(component.license, fontSize = 13.sp, lineHeight = 18.sp, color = colors.primary)
                        Text(component.copyright, fontSize = 13.sp, lineHeight = 18.sp, color = colors.textSecondary)
                        component.note?.let {
                            Text(
                                stringResource(it),
                                modifier = Modifier.padding(top = 8.dp),
                                fontSize = 14.sp, lineHeight = 20.sp, color = colors.textSecondary,
                            )
                        }
                        // Wraps: with a large font the two do not fit side by side.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            TextButton(onClick = { reading = component }, contentPadding = PaddingValues(0.dp)) {
                                Text(stringResource(R.string.licenses_read), fontSize = 14.sp, color = colors.primary)
                            }
                            TextButton(onClick = { openLink(context, component.url, noBrowser) }, contentPadding = PaddingValues(0.dp)) {
                                Text(
                                    stringResource(if (component.openSource) R.string.licenses_source else R.string.licenses_google_terms),
                                    fontSize = 14.sp, color = colors.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    reading?.let { LicenseTextSheet(it, onDismiss = { reading = null }) }
}

@Composable
private fun LicenseTextSheet(component: LicensedComponent, onDismiss: () -> Unit) {
    val colors = SlayerTheme.colors
    val context = LocalContext.current
    // Read off the main thread: Google's notices alone are 400 KB.
    val paragraphs by produceState(emptyList<String>(), component) {
        value = withContext(Dispatchers.IO) { component.texts.flatMap { licenseParagraphs(readLicense(context, it)) } }
    }
    FullScreenSheet(onDismiss = onDismiss, header = { SheetTitle(component.name) }) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(paragraphs) { Text(it, fontSize = 13.sp, lineHeight = 19.sp, color = colors.textSecondary) }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = SlayerTheme.colors.primary)
}

private fun readLicense(context: Context, name: String): String = try {
    context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
} catch (e: IOException) {
    e.message ?: name
}

private fun openLink(context: Context, url: String, noBrowser: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, noBrowser, Toast.LENGTH_SHORT).show()
    }
}
