@file:OptIn(ExperimentalMaterial3Api::class)

package com.fayaz.scan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.fayaz.scan.data.DocRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TextScreen(repo: DocRepository, id: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var text by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("Reading text…") }

    LaunchedEffect(id) {
        if (text == null) {
            val doc = repo.get(id)
            text = if (doc == null) {
                ""
            } else {
                try {
                    withContext(Dispatchers.IO) {
                        repo.recognizeText(doc) { i, n -> progress = "Reading page $i of $n…" }
                    }
                } catch (e: Exception) {
                    "Could not read text: ${e.message}"
                }
            }
        }
    }

    val result = text
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Extracted text") },
                actions = {
                    if (!result.isNullOrBlank()) {
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(result))
                            toast(context, "Text copied")
                        }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy") }
                        IconButton(onClick = { shareText(context, result) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share")
                        }
                    }
                },
            )
        },
    ) { pad ->
        if (result == null) {
            Column(
                Modifier
                    .padding(pad)
                    .fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Text(progress, modifier = Modifier.padding(top = 16.dp))
            }
        } else {
            SelectionContainer(
                Modifier
                    .padding(pad)
                    .fillMaxSize()
            ) {
                Text(
                    result.ifBlank { "No text was found on these pages." },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                )
            }
        }
    }
}
