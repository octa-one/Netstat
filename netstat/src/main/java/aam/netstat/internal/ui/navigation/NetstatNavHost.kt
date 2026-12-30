package aam.netstat.internal.ui.navigation

import aam.netstat.internal.ui.common.NetstatSnackbarScope
import aam.netstat.internal.ui.detail.BodyDetailScreen
import aam.netstat.internal.ui.detail.QueryParamsScreen
import aam.netstat.internal.ui.detail.TransactionDetailScreen
import aam.netstat.internal.ui.detail.WebSocketAnalyticsScreen
import aam.netstat.internal.ui.detail.ConnectionScreen
import aam.netstat.internal.ui.detail.WebSocketFrameDetailScreen
import aam.netstat.internal.ui.detail.cookies.CookieViewerScreen
import aam.netstat.internal.ui.detail.tls.CertificateDetailScreen
import aam.netstat.internal.ui.detail.tls.TlsDetailScreen
import aam.netstat.internal.ui.list.TransactionListScreen
import aam.netstat.internal.ui.mock.MockEditorScreen
import aam.netstat.internal.ui.mock.MocksScreen
import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
internal fun NetstatNavHost(
    /** Opens the list on the clear-all confirmation (notification Clear action, 2o → 2q). */
    requestClearAll: Boolean = false,
    onClearAllRequestHandled: () -> Unit = {},
    /** Preset string the app was launched with — the list opens filtered by it. */
    launchPreset: String? = null,
    onLaunchPresetHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    NetstatSnackbarScope {
    NavHost(
        navController,
        startDestination = "list",
        modifier = Modifier.background(NetstatColors.Screen),
        enterTransition = { slideIntoContainer(SlideDirection.Start, PageOpen) },
        exitTransition = { slideOutOfContainer(SlideDirection.Start, PageOpen) },
        popEnterTransition = { slideIntoContainer(SlideDirection.End, PageSlide) },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, PageSlide) },
        // The back gesture drags the same movement. Left out, it is the library's own: the page
        // shrinks and the one under it fades in.
        predictivePopEnterTransition = { slideIntoContainer(SlideDirection.End, PageSlide) },
        predictivePopExitTransition = { slideOutOfContainer(SlideDirection.End, PageSlide) },
    ) {
        composable("list") { entry ->
            // A socket screen asks for the feed scoped to it (3i) by handing the request back here
            // and popping — there is one list, not a second one per socket.
            val scopeId by entry.savedStateHandle
                .getStateFlow(SCOPE_ID, 0L)
                .collectAsState()
            val scopeName by entry.savedStateHandle
                .getStateFlow<String?>(SCOPE_NAME, null)
                .collectAsState()
            val scopeProtocol by entry.savedStateHandle
                .getStateFlow<String?>(SCOPE_PROTOCOL, null)
                .collectAsState()
            val deletedId by entry.savedStateHandle
                .getStateFlow(DELETED_ID, 0L)
                .collectAsState()
            val mutedKey by entry.savedStateHandle
                .getStateFlow<String?>(MUTED_KEY, null)
                .collectAsState()
            val mutedId by entry.savedStateHandle
                .getStateFlow(MUTED_ID, 0L)
                .collectAsState()
            TransactionListScreen(
                onTransactionClick = { id -> navController.from(entry) { navigate("detail/$id") } },
                onConnectionClick = { id -> navController.from(entry) { navigate("connection/$id") } },
                onFrameClick = { frameId -> navController.from(entry) { navigate("frame/$frameId") } },
                onMocks = { navController.from(entry) { navigate("mocks") } },
                requestClearAll = requestClearAll,
                onClearAllRequestHandled = onClearAllRequestHandled,
                launchPreset = launchPreset,
                onLaunchPresetHandled = onLaunchPresetHandled,
                scopedId = scopeId.takeIf { it != 0L },
                scopedName = scopeName,
                scopedProtocol = scopeProtocol,
                onScopeHandled = {
                    entry.savedStateHandle[SCOPE_ID] = 0L
                    entry.savedStateHandle[SCOPE_NAME] = null
                    entry.savedStateHandle[SCOPE_PROTOCOL] = null
                },
                deletedId = deletedId.takeIf { it != 0L },
                onDeletedHandled = { entry.savedStateHandle[DELETED_ID] = 0L },
                mutedConnectionKey = mutedKey,
                mutedConnectionId = mutedId.takeIf { it != 0L },
                onMuteHandled = {
                    entry.savedStateHandle[MUTED_KEY] = null
                    entry.savedStateHandle[MUTED_ID] = 0L
                },
            )
        }
        composable(
            "detail/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            TransactionDetailScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onNavigateToCookies = { txId -> navController.from(backStackEntry) { navigate("cookies/$txId") } },
                onNavigateToBody = { type -> navController.from(backStackEntry) { navigate("detail/$id/body/$type") } },
                onNavigateToTls = { navController.from(backStackEntry) { navigate("detail/$id/tls") } },
                onNavigateToQueryParams = { navController.from(backStackEntry) { navigate("detail/$id/query-params") } },
                onMock = { navController.from(backStackEntry) { navigate("mock?from=$id") } },
            )
        }
        composable("mocks") { backStackEntry ->
            MocksScreen(
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onOpen = { ruleId -> navController.from(backStackEntry) { navigate("mock?rule=$ruleId") } },
                onAdd = { navController.from(backStackEntry) { navigate("mock") } },
            )
        }
        // An existing rule, a new one filled in from a captured call, or, with neither, an empty one.
        composable(
            "mock?rule={rule}&from={from}",
            arguments = listOf(
                navArgument("rule") { type = NavType.StringType; nullable = true },
                navArgument("from") { type = NavType.LongType; defaultValue = 0L },
            ),
        ) { backStackEntry ->
            MockEditorScreen(
                ruleId = backStackEntry.arguments?.getString("rule"),
                transactionId = backStackEntry.arguments?.getLong("from")?.takeIf { it != 0L },
                onBack = { navController.from(backStackEntry) { popBackStack() } },
            )
        }
        composable(
            "detail/{id}/body/{type}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("type") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            val type = backStackEntry.arguments?.getString("type") ?: return@composable
            BodyDetailScreen(
                transactionId = id,
                type = type,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
            )
        }
        composable(
            "detail/{id}/tls",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            TlsDetailScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onCertificateClick = { index -> navController.from(backStackEntry) { navigate("detail/$id/tls/cert/$index") } },
            )
        }
        composable(
            "detail/{id}/tls/cert/{index}",
            arguments = listOf(
                navArgument("id") { type = NavType.LongType },
                navArgument("index") { type = NavType.IntType },
            ),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            val index = backStackEntry.arguments?.getInt("index") ?: return@composable
            CertificateDetailScreen(
                transactionId = id,
                chainIndex = index,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
            )
        }
        composable(
            "detail/{id}/query-params",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            QueryParamsScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
            )
        }
        composable(
            "connection/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            ConnectionScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onFrameClick = { frameId -> navController.from(backStackEntry) { navigate("frame/$frameId") } },
                onViewFrames = { txId, name, protocol -> navController.from(backStackEntry) { scopeListToConnection(txId, name, protocol = protocol) } },
                onViewAnalytics = { txId -> navController.from(backStackEntry) { navigate("connection/$txId/analytics") } },
                // The handshake's TLS is stored as a response like any other, so the HTTP screen
                // reads it unchanged.
                onNavigateToTls = { txId -> navController.from(backStackEntry) { navigate("detail/$txId/tls") } },
                onDeleted = {
                    // Back to the list, not one step: the socket screen may have been opened from
                    // one of its frames. The list leaves a scope on the deleted socket itself.
                    navController.getBackStackEntry("list").savedStateHandle[DELETED_ID] = id
                    navController.from(backStackEntry) { popBackStack("list", inclusive = false) }
                },
                onMuteMessages = { txId, key -> navController.from(backStackEntry) { muteInList(txId, key) } },
            )
        }
        composable(
            "connection/{id}/analytics",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            WebSocketAnalyticsScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onViewFrames = { txId, name, protocol -> navController.from(backStackEntry) { scopeListToConnection(txId, name, protocol = protocol) } },
            )
        }
        composable(
            "frame/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            WebSocketFrameDetailScreen(
                frameId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
                onNavigateToConnection = { txId -> navController.from(backStackEntry) { navigate("connection/$txId") } },
            )
        }
        composable(
            "cookies/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getLong("id") ?: return@composable
            CookieViewerScreen(
                transactionId = id,
                onBack = { navController.from(backStackEntry) { popBackStack() } },
            )
        }
    }
}
}

/**
 * Leaves [page], unless that has been done: a page sliding out can still be tapped, and a second tap
 * would open another page or close the one underneath. A page just opened can be left at once.
 */
private inline fun NavHostController.from(page: NavBackStackEntry, go: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == page.id) go()
}

/**
 * One page pushes the other out, side by side and both opaque. Not a fade: two half-transparent
 * pages show each other's text, and the window behind them, for as long as it runs.
 */
private val PageSlide = tween<IntOffset>(durationMillis = 280, easing = FastOutSlowInEasing)

/**
 * Opening waits a moment first: a new page is read and composed in those frames, still off screen.
 * Started at the tap, the slide lost them, so it jumped most of the way and stopped there, blank.
 * Going back needs no wait, since that page has its data already.
 */
private val PageOpen = tween<IntOffset>(durationMillis = 280, delayMillis = 140, easing = FastOutSlowInEasing)

private const val SCOPE_ID = "scopedId"
private const val SCOPE_NAME = "scopedName"
private const val SCOPE_PROTOCOL = "scopedProtocol"
private const val DELETED_ID = "deletedId"
private const val MUTED_KEY = "mutedConnectionKey"
private const val MUTED_ID = "mutedConnectionId"

/**
 * Hides a connection's messages from the timeline, asked for on that connection's own screen. The
 * mute is a list filter with its Undo on the list's snackbar, so the request is handed to the list
 * and the user is taken there to see what it did — the same hand-off as a scope.
 */
private fun NavHostController.muteInList(transactionId: Long, key: String) {
    val listEntry = getBackStackEntry("list")
    listEntry.savedStateHandle[MUTED_ID] = transactionId
    listEntry.savedStateHandle[MUTED_KEY] = key
    popBackStack("list", inclusive = false)
}

/**
 * Sends the user back to the one transaction list, scoped to a connection's messages (3i/3k) instead of opening a second list per connection. The request
 * rides on the list entry's saved state so the existing screen, and its paging, is reused rather
 * than recreated.
 */
private fun NavHostController.scopeListToConnection(
    transactionId: Long,
    name: String,
    protocol: String? = null,
) {
    val listEntry = getBackStackEntry("list")
    listEntry.savedStateHandle[SCOPE_ID] = transactionId
    listEntry.savedStateHandle[SCOPE_NAME] = name
    listEntry.savedStateHandle[SCOPE_PROTOCOL] = protocol
    popBackStack("list", inclusive = false)
}
