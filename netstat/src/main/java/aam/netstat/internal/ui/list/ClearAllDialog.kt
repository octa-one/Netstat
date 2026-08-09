package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatConfirmDialog
import androidx.compose.runtime.Composable

/**
 * The destructive confirmation of design 2q. Bookmarks were cut from the product, so the
 * reassurance line only mentions saved presets. Chrome lives in the shared
 * [NetstatConfirmDialog] — the same card now also guards the per-transaction delete (2h),
 * the preset delete (2n) and the notification's Clear action (2o).
 */
@Composable
internal fun ClearAllDialog(
    transactionCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NetstatConfirmDialog(
        title = "Clear all transactions?",
        message = "$transactionCount captured transactions and their stored bodies will be deleted " +
            "from this device. Saved presets are kept.",
        confirmLabel = "Clear all",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
