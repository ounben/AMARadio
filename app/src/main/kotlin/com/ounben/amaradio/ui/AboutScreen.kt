package com.ounben.amaradio.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.R

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = stringResource(R.string.version_name)
    val versionCode = remember(context) {
        try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
        } catch (t: Throwable) {
            android.util.Log.w("AboutScreen", "Failed to read package versionCode", t)
            169L
        }
    }
    val fullVersion = "$version ($versionCode)"

    val aboutText = stringResource(R.string.about_text)
    
    val annotatedString = buildAnnotatedString {
        append(aboutText)
        
        // Find URLs
        val urlRegex = "(https?://[\\w-]+(\\.[\\w-]+)+(/\\S*)?)".toRegex()
        urlRegex.findAll(aboutText).forEach { result ->
            addStyle(
                style = SpanStyle(
                    color = AmaradioAmber,
                    textDecoration = TextDecoration.Underline,
                    fontWeight = FontWeight.Bold
                ),
                start = result.range.first,
                end = result.range.last + 1
            )
            addStringAnnotation(
                tag = "URL",
                annotation = result.value,
                start = result.range.first,
                end = result.range.last + 1
            )
        }
        
        // Find Emails
        val emailRegex = "([a-zA-Z0-9._-]+@[a-zA-Z0-9._-]+\\.[a-zA-Z0-9_-]+)".toRegex()
        emailRegex.findAll(aboutText).forEach { result ->
            addStyle(
                style = SpanStyle(
                    color = AmaradioAmber,
                    textDecoration = TextDecoration.Underline,
                    fontWeight = FontWeight.Bold
                ),
                start = result.range.first,
                end = result.range.last + 1
            )
            addStringAnnotation(
                tag = "EMAIL",
                annotation = result.value,
                start = result.range.first,
                end = result.range.last + 1
            )
        }
    }

    val scrollState = rememberScrollState()
    BindScrollNavigation(scrollState = scrollState)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val headerHorizontalPadding = adaptiveHorizontalContentPadding(
            availableWidth = maxWidth,
            baseHorizontalPadding = 8.dp,
        )
        val contentHorizontalPadding = adaptiveHorizontalContentPadding(
            availableWidth = maxWidth,
            baseHorizontalPadding = 24.dp,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
        ) {
            // Internal Back Button Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = headerHorizontalPadding, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_back))
                }
                Text(
                    text = stringResource(R.string.settings_about),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentHorizontalPadding, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                color = AmaradioAmber,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.ad_free_promise),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = stringResource(R.string.about_version, fullVersion),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            val websiteUrl = stringResource(R.string.app_website)
            Text(
                text = websiteUrl,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = AmaradioAmber,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable {
                    try {
                        uriHandler.openUri(websiteUrl)
                    } catch (t: Throwable) {
                        android.util.Log.w("AboutScreen", "Failed to open website URL: $websiteUrl", t)
                    }
                }
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            SelectionContainer {
                @Suppress("DEPRECATION")
                ClickableText(
                    text = annotatedString,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textAlign = TextAlign.Start,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    onClick = { offset ->
                        annotatedString.getStringAnnotations(tag = "URL", start = offset, end = offset)
                            .firstOrNull()?.let { annotation ->
                                try {
                                    uriHandler.openUri(annotation.item)
                                } catch (t: Throwable) {
                                    android.util.Log.w("AboutScreen", "Failed to open URL: ${annotation.item}", t)
                                }
                            }
                        
                        annotatedString.getStringAnnotations(tag = "EMAIL", start = offset, end = offset)
                            .firstOrNull()?.let { annotation ->
                                try {
                                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:${annotation.item}")
                                    }
                                    com.ounben.amaradio.Utils.safeStartActivity(context, intent, R.string.error_no_browser)
                                } catch (t: Throwable) {
                                    android.util.Log.w("AboutScreen", "Failed to open email intent", t)
                                }
                            }
                    }
                )
            }
        }
        }
    }
}
