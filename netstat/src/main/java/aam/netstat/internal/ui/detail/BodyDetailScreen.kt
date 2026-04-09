package aam.netstat.internal.ui.detail

import aam.netstat.internal.di.transactionDetailFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BodyDetailScreen(
    transactionId: Long,
    type: String,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val currentDetail = detail ?: return
    val isRequest = type == "request"
    val bodyRef = if (isRequest) currentDetail.request?.bodyRef else currentDetail.response?.bodyRef
    val contentType = if (isRequest) currentDetail.request?.contentType else currentDetail.response?.contentType
    val bodySize = if (isRequest) currentDetail.request?.size ?: 0L else currentDetail.response?.size ?: 0L

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isRequest) "Request Body" else "Response Body") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { innerPadding ->
        BodySection(
            bodyRef = bodyRef,
            contentType = contentType,
            bodySize = bodySize,
            getBodyFile = viewModel::getBodyFile,
            getBodyBytes = viewModel::getBodyBytes,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true)
@Composable
private fun BodyDetailScreenPreview() {
    NetstatTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Response Body") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            },
        ) { innerPadding ->
            BodySection(
                bodyRef = null,
                contentType = null,
                bodySize = 0L,
                getBodyFile = { null },
                getBodyBytes = { null },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        }
    }
}
