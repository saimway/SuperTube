package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class MediaQualitySelectorOption<T>(
    val item: T,
    val height: Int,
    val label: String,
    val selected: Boolean,
    val supportingText: String? = null,
    val codecKey: String = "",
    val codecLabel: String = "",
    val isHdr: Boolean = false,
    val hdrLabel: String = "HDR",
)

@Composable
fun <T> MediaQualitySelectorContent(
    options: List<MediaQualitySelectorOption<T>>,
    groupedByResolution: Boolean,
    onOptionSelected: (T) -> Unit,
) {
    if (!groupedByResolution) {
        val sorted = options.sortedWith(compareByDescending<MediaQualitySelectorOption<T>> { it.height }.thenByDescending { it.isHdr })
        FlowRowGroup {
            sorted.forEachIndexed { index, option ->
                val displayTitle =
                    if (option.isHdr && !option.label.contains(option.hdrLabel, ignoreCase = true)) {
                        "${option.label} ${option.hdrLabel}"
                    } else {
                        option.label
                    }
                FlowSelectionRow(
                    title = displayTitle,
                    supportingText = option.supportingText,
                    selected = option.selected,
                    shape = flowRowGroupShape(index, sorted.size),
                    onClick = { onOptionSelected(option.item) },
                )
            }
        }
        return
    }

    val auto = options.firstOrNull { it.height == 0 }
    val resolutions =
        options
            .filter { it.height != 0 }
            .groupBy { it.height to it.isHdr }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<Pair<Int, Boolean>, List<MediaQualitySelectorOption<T>>>> {
                    it.key.first
                }.thenByDescending { it.key.second },
            )
            .map { it.value }
    val rowCount = resolutions.size + if (auto == null) 0 else 1
    FlowRowGroup {
        if (auto != null) {
            FlowSelectionRow(
                title = auto.label,
                selected = auto.selected,
                shape = flowRowGroupShape(0, rowCount),
                onClick = { onOptionSelected(auto.item) },
            )
        }
        resolutions.forEachIndexed { index, group ->
            val rowIndex = index + if (auto == null) 0 else 1
            val codecOptions = group.filter { it.codecKey.isNotBlank() || it.codecLabel.isNotBlank() }
            if (codecOptions.isEmpty()) {
                val option = group.first()
                val displayTitle =
                    if (option.isHdr && !option.label.contains(option.hdrLabel, ignoreCase = true)) {
                        "${option.label} ${option.hdrLabel}"
                    } else {
                        option.label
                    }
                FlowSelectionRow(
                    title = displayTitle,
                    supportingText = option.supportingText,
                    selected = option.selected,
                    shape = flowRowGroupShape(rowIndex, rowCount),
                    onClick = { onOptionSelected(option.item) },
                )
            } else {
                val first = group.first()
                MediaQualitySelectorCodecRow(
                    qualityLabel = first.baseResolutionLabel(),
                    isHdr = first.isHdr,
                    hdrLabel = first.hdrLabel,
                    codecOptions = codecOptions,
                    shape = flowRowGroupShape(rowIndex, rowCount),
                    onOptionSelected = onOptionSelected,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> MediaQualitySelectorCodecRow(
    qualityLabel: String,
    isHdr: Boolean,
    hdrLabel: String,
    codecOptions: List<MediaQualitySelectorOption<T>>,
    shape: Shape,
    onOptionSelected: (T) -> Unit,
) {
    val rowSelected = codecOptions.any { it.selected }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.width(88.dp),
        ) {
            Text(
                text = qualityLabel,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (rowSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (rowSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (isHdr) {
                Text(
                    text = hdrLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier =
                        Modifier
                            .padding(top = 2.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            codecOptions.forEach { option ->
                FlowFilterChip(
                    label = option.codecLabel.ifBlank { option.label },
                    selected = option.selected,
                    onClick = { onOptionSelected(option.item) },
                )
            }
        }
    }
}

private fun MediaQualitySelectorOption<*>.baseResolutionLabel(): String =
    if (codecLabel.isNotBlank() && label.endsWith(" $codecLabel")) {
        label.removeSuffix(" $codecLabel")
    } else {
        label
    }

private fun MediaQualitySelectorOption<*>.resolutionLabel(): String =
    baseResolutionLabel().let { base ->
        if (isHdr && !base.contains(hdrLabel, ignoreCase = true)) "$base $hdrLabel" else base
    }
