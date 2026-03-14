package org.eu.nl.syu.yareader.ui.screens

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.Utils
import org.eu.nl.syu.yareader.SettingsManager
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    version: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val appName = stringResource(R.string.app_name)
    val buildType = BuildConfig.BUILD_TYPE

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_activity_about)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_logo_200x200),
                    contentDescription = appName,
                    modifier = Modifier.size(100.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = appName,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.version_s, version),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.build_type_s, buildType),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            AboutWebView(version = version)
        }
    }
}

@Composable
fun AboutWebView(version: String) {
    val context = LocalContext.current
    val resources = context.resources
    val appName = stringResource(R.string.app_name)

    // Bridge derived values from Compose theme to WebView
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val linkColor = MaterialTheme.colorScheme.primary.toArgb()

    val replacementMap = remember(version, appName, textColor, linkColor) {
        val map = HashMap<String, String>()
        map["@TEXT_COLOR@"] = Utils.colorToHtmlHexString(textColor, false)
        map["@LINK_COLOR@"] = Utils.colorToHtmlHexString(linkColor, false)
        map["@APP_NAME@"] = appName
        map["@APP_VERSION@"] = version
        map
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(Color.TRANSPARENT)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        return processAboutRequest(request?.url?.toString(), resources, replacementMap)
                    }
                }
                
                // Load localized content
                val mainFileName = findMainAboutFile(resources)
                loadUrl("help:///about/${mainFileName}")
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 400.dp) // HeightIn to allow expansion or scrolling containment
    )
}

private fun findMainAboutFile(resources: android.content.res.Resources): String {
    val candidates = arrayOf(
        "about_main_${SettingsManager.activeLang.langTag}.html",
        "about_main_${SettingsManager.activeLang.language}.html",
        "about_main_en.html"
    )
    for (candidate in candidates) {
        try {
            val stream = resources.assets.open(candidate)
            stream.close()
            return candidate
        } catch (_: Exception) {}
    }
    return "about_main_en.html"
}

private fun processAboutRequest(
    url: String?,
    resources: android.content.res.Resources,
    replacements: Map<String, String>
): WebResourceResponse? {
    if (url != null && url.startsWith("help:///about/")) {
        val fileName = url.substring(14)
        val assetMan = resources.assets
        var data: String
        var statusCode: Int
        var reasonPhrase: String
        
        try {
            val istream = assetMan.open(fileName)
            val reader = InputStreamReader(istream, StandardCharsets.UTF_8)
            val buffer = CharArray(4096)
            val builder = StringBuilder()
            var read: Int
            while (reader.read(buffer).also { read = it } != -1) {
                builder.appendRange(buffer, 0, read)
            }
            istream.close()
            
            data = builder.toString()
            for ((key, value) in replacements) {
                data = data.replace(key, value)
            }
            statusCode = 200
            reasonPhrase = "OK"
        } catch (e: Exception) {
            statusCode = if (e is FileNotFoundException) 404 else 500
            reasonPhrase = if (e is FileNotFoundException) "Not Found" else "Internal Error"
            data = e.toString()
        }
        
        val response = WebResourceResponse(
            "text/html",
            "utf-8",
            ByteArrayInputStream(data.toByteArray(StandardCharsets.UTF_8))
        )
        response.setStatusCodeAndReasonPhrase(statusCode, reasonPhrase)
        return response
    }
    return null
}
