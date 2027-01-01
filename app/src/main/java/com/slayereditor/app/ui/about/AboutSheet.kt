package com.slayereditor.app.ui.about

import androidx.core.net.toUri
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.R
import com.slayereditor.app.ui.theme.SlayerTheme

@Composable
fun AboutSheet(
    onDismiss: () -> Unit,
    isKeyboardEnabled: Boolean,
    reportAvailable: Boolean = false,
    onSendReport: () -> Unit = {},
) {
    val colors = SlayerTheme.colors
    val context = LocalContext.current
    val noBrowser = stringResource(R.string.link_no_browser)
    val versionName = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0" } catch (_: Exception) { "1.0.0" }
    }
    val qrBitmap = remember {
        try {
            context.assets.open("buymeacoffee_qr.png").use { inputStream ->
                val bytes = inputStream.readBytes()
                val boundsOptions = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
                
                val targetSize = 512
                var sampleSize = 1
                if (boundsOptions.outHeight > targetSize || boundsOptions.outWidth > targetSize) {
                    val halfHeight = boundsOptions.outHeight / 2
                    val halfWidth = boundsOptions.outWidth / 2
                    while ((halfHeight / sampleSize) >= targetSize && (halfWidth / sampleSize) >= targetSize) {
                        sampleSize *= 2
                    }
                }
                
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)?.asImageBitmap()
            }
        } catch (_: Exception) { null }
    }

    var showLicenses by remember { mutableStateOf(false) }

    FullScreenSheet(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_about_logo),
                        contentDescription = stringResource(R.string.app_icon),
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primary.copy(alpha = 0.15f))
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        stringResource(R.string.app_name),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary
                    )
                    Text(
                        stringResource(R.string.about_slogan),
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        stringResource(R.string.about_description),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        lineHeight = 20.sp,
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        stringResource(R.string.about_languages),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        lineHeight = 20.sp,
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        stringResource(R.string.about_features),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        lineHeight = 20.sp,
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        stringResource(R.string.developed_by),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textSecondary,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Wyllian Bezerra da Silva",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text
                    )
                    TextButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, "https://wyllian.pro.br/".toUri())
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                                android.widget.Toast.makeText(context, noBrowser, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            "https://wyllian.pro.br",
                            fontSize = 14.sp,
                            color = colors.primary
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        stringResource(R.string.version_number, versionName),
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                    TextButton(onClick = { showLicenses = true }, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.licenses_title), fontSize = 14.sp, color = colors.primary)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                    Text(
                        stringResource(R.string.about_free_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.about_free_text),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        lineHeight = 20.sp,
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        stringResource(R.string.about_why_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.about_why_text),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        lineHeight = 20.sp,
                    )
                }
            }

            if (reportAvailable) {
                Spacer(Modifier.height(20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                        Text(
                            stringResource(R.string.about_report_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.about_report_text),
                            fontSize = 14.sp,
                            color = colors.textSecondary,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onSendReport, shape = RoundedCornerShape(24.dp)) {
                            Icon(Icons.Default.Email, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.recovery_share_report), color = colors.primary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.support_project),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )

                    Spacer(Modifier.height(16.dp))

                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = stringResource(R.string.buy_me_a_coffee_qr),
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        stringResource(R.string.scan_qr_to_support),
                        fontSize = 13.sp,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, "https://buymeacoffee.com/wyllian".toUri())
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                                android.widget.Toast.makeText(context, noBrowser, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFDD00)),
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        Icon(Icons.Default.Coffee, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.buy_me_a_coffee), color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
            }
        }

    if (showLicenses) LicensesSheet(onDismiss = { showLicenses = false })
}
