package aam.netstat.internal.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import aam.netstat.internal.ui.export.ExportSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

private val httpTabs = listOf("Overview", "Request", "Response")
private val wsTabs = listOf("Overview", "Request", "Response", "Frames")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onNavigateToCookies: (Long) -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = TransactionDetailViewModel.Factory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val wsFrames by viewModel.wsFrames.collectAsState(initial = emptyList())
    val wsStats by viewModel.wsStats.collectAsState(initial = emptyList())
    val currentDetail = detail
    val isWebSocket = currentDetail?.transaction?.type == "websocket"
    val tabs = if (isWebSocket) wsTabs else httpTabs
    val pagerState = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    var showExportSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentDetail?.let {
                            if (isWebSocket) "WS ${it.request?.path ?: it.request?.url ?: ""}"
                            else "${it.request?.method ?: ""} ${it.request?.path ?: ""}"
                        } ?: "Loading...",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showExportSheet = true }) {
                        Icon(Icons.Default.Share, contentDescription = "Export")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        text = { Text(title) },
                    )
                }
            }

            if (currentDetail == null) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (page) {
                        0 -> OverviewTab(
                            detail = currentDetail,
                            wsStats = if (isWebSocket) wsStats else null,
                            onNavigateToCookies = { onNavigateToCookies(transactionId) },
                        )
                        1 -> RequestTab(currentDetail, viewModel::getBodyFile, viewModel::getBodyBytes)
                        2 -> ResponseTab(currentDetail, viewModel::getBodyFile, viewModel::getBodyBytes)
                        3 -> if (isWebSocket) WebSocketFrameList(frames = wsFrames)
                    }
                }
            }
        }
    }

    if (showExportSheet) {
        ExportSheet(
            transactionIds = listOf(transactionId),
            onDismiss = { showExportSheet = false },
        )
    }
}
