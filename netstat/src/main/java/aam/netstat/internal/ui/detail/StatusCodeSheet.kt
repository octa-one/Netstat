package aam.netstat.internal.ui.detail

import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.HeaderValueRow
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Design 1s scrim: rgba(20,22,30,.34). */
private val SheetScrim = Color(0x5714161E)

/** Width of the name column in the "In this response" card (1s). */
private val RelatedKeyWidth = 132.dp

/**
 * Design 1s — "status code explained". Opened from the info icon on the Status stat cell:
 * the code in its status color with a class chip, the wrapping reason phrase, a plain-language
 * description, the response headers that matter for this code, and the common causes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatusCodeSheet(
    statusCode: Int,
    status: String,
    responseHeaders: String?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Only the headers this code actually explains, taken from what was already captured.
    val related = remember(statusCode, responseHeaders) {
        val wanted = HttpCodeExplanations.explanation(statusCode).relatedHeaders
        if (wanted.isEmpty()) {
            emptyList()
        } else {
            HeaderParser.parse(responseHeaders)
                .filter { (name, _) -> wanted.any { it.equals(name, ignoreCase = true) } }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NetstatColors.Screen,
        scrimColor = SheetScrim,
        dragHandle = {
            Box(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.Outline))
            }
        },
    ) {
        StatusCodeSheetContent(
            statusCode = statusCode,
            status = status,
            related = related,
            onClose = onDismiss,
        )
    }
}

/** The sheet's body, hoisted so it can be previewed outside a [ModalBottomSheet]. */
@Composable
private fun StatusCodeSheetContent(
    statusCode: Int,
    status: String,
    related: List<Pair<String, List<String>>>,
    onClose: () -> Unit,
) {
    val role = statusColors(statusCode, status)
    val explanation = remember(statusCode) { HttpCodeExplanations.explanation(statusCode) }
    val phrase = remember(statusCode) { HttpCodeExplanations.reasonPhrase(statusCode) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 18.dp, top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        statusCode.toString(),
                        style = NetstatType.StatValue.copy(
                            fontSize = 26.sp,
                            letterSpacing = (-0.02).em,
                            color = role.content,
                        ),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        HttpCodeExplanations.statusClass(statusCode),
                        style = NetstatType.Chip.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.04.em,
                            color = role.content,
                        ),
                        modifier = Modifier
                            .clip(NetstatShapes.Chip)
                            .background(role.container)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (phrase.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        phrase,
                        style = NetstatType.BannerTitle.copy(fontSize = 16.sp, lineHeight = 21.sp),
                    )
                }
            }
            Box(
                modifier = Modifier.padding(top = 2.dp).size(38.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = NetstatColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                inlineMono(explanation.description),
                style = NetstatType.Body.copy(fontSize = 14.sp, lineHeight = 21.sp),
            )

            if (related.isNotEmpty()) {
                Column {
                    SheetLabel("In this response")
                    Spacer(Modifier.height(10.dp))
                    NetstatCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                        related.forEachIndexed { index, (name, values) ->
                            if (index > 0) CardRowDivider()
                            HeaderValueRow(name = name, values = values, keyWidth = RelatedKeyWidth)
                        }
                    }
                }
            }

            if (explanation.causes.isNotEmpty()) {
                Column {
                    SheetLabel("Common causes")
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        explanation.causes.forEach { CauseRow(it) }
                    }
                }
            }
        }
    }
}

/** Uppercase sheet section label — tracked a touch wider than the card labels (1s uses .08em). */
@Composable
private fun SheetLabel(text: String) {
    Text(text.uppercase(), style = NetstatType.SectionLabel.copy(letterSpacing = 0.88.sp))
}

@Composable
private fun CauseRow(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(NetstatColors.DotSeparator),
        )
        Text(
            inlineMono(text),
            style = NetstatType.Body.copy(lineHeight = 19.sp),
        )
    }
}

/**
 * Renders `backticked` runs of [text] in the mono family — the design's inline header/field
 * names inside explanatory copy.
 */
private fun inlineMono(text: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < text.length) {
        val open = text.indexOf('`', index)
        if (open < 0) {
            append(text.substring(index))
            return@buildAnnotatedString
        }
        append(text.substring(index, open))
        val close = text.indexOf('`', open + 1)
        if (close < 0) {
            append(text.substring(open))
            return@buildAnnotatedString
        }
        withStyle(
            SpanStyle(
                fontFamily = MonoFamily,
                fontSize = 12.5.sp,
                color = NetstatColors.TextPrimary,
            ),
        ) {
            append(text.substring(open + 1, close))
        }
        index = close + 1
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 560)
@Composable
private fun StatusCodeSheet407Preview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen)) {
            StatusCodeSheetContent(
                statusCode = 407,
                status = "success",
                related = listOf(
                    "proxy-authenticate" to listOf("Basic realm=\"corp-egress\""),
                    "via" to listOf("1.1 corp-proxy.internal"),
                ),
                onClose = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 560)
@Composable
private fun StatusCodeSheet204Preview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen)) {
            StatusCodeSheetContent(
                statusCode = 204,
                status = "success",
                related = listOf("content-length" to listOf("0")),
                onClose = {},
            )
        }
    }
}
