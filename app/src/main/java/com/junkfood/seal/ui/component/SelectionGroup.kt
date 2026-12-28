package com.junkfood.seal.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junkfood.seal.ui.common.LocalFixedColorRoles
import com.junkfood.seal.ui.theme.SealTheme

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun SelectionGroupRow(
    modifier: Modifier = Modifier,
    content: @Composable SelectionGroupScope.() -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.selectableGroup(),
    ) {
        val scope = remember { SelectionGroupScope(this) }
        content.invoke(scope)
    }
}

@Composable
fun DistributedSelectionGroupRow(
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 6.dp,
    lineSpacing: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier.fillMaxWidth().selectableGroup(),
    ) { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(0, 0) {}
        }
        val hGap = itemSpacing.roundToPx()
        val vGap = lineSpacing.roundToPx()
        val maxW = constraints.maxWidth
        val intrinsicWidths =
            measurables.map { it.maxIntrinsicWidth(Int.MAX_VALUE).coerceAtLeast(0).coerceAtMost(maxW) }

        val rows = mutableListOf<MutableList<Int>>()
        var currentRow = mutableListOf<Int>()
        var currentRowWidth = 0
        for (i in measurables.indices) {
            val iw = intrinsicWidths[i]
            if (currentRow.isEmpty() || currentRowWidth + hGap + iw <= maxW) {
                if (currentRow.isNotEmpty()) currentRowWidth += hGap
                currentRow.add(i)
                currentRowWidth += iw
            } else {
                rows.add(currentRow)
                currentRow = mutableListOf(i)
                currentRowWidth = iw
            }
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
        }

        val placedRows =
            rows.map { row ->
                val naturalSum = row.sumOf { intrinsicWidths[it] } + hGap * (row.size - 1)
                val slack = (maxW - naturalSum).coerceAtLeast(0)
                val baseExtra = slack / row.size
                val rem = slack % row.size
                row.mapIndexed { pos, idx ->
                    val targetW =
                        (intrinsicWidths[idx] + baseExtra + if (pos < rem) 1 else 0).coerceAtMost(
                            maxW
                        )
                    measurables[idx].measure(
                        Constraints(
                            minWidth = targetW,
                            maxWidth = targetW,
                            minHeight = 0,
                            maxHeight = constraints.maxHeight,
                        )
                    )
                }
            }

        val rowHeights = placedRows.map { row -> row.maxOf { it.height } }
        val totalHeight = rowHeights.sum() + vGap * (rows.size - 1).coerceAtLeast(0)
        layout(maxW, totalHeight) {
            var y = 0
            placedRows.forEachIndexed { rowIndex, rowPlaceables ->
                val rowHeight = rowHeights[rowIndex]
                var x = 0
                rowPlaceables.forEach { placeable ->
                    val yOffset = (rowHeight - placeable.height) / 2
                    placeable.placeRelative(x, y + yOffset)
                    x += placeable.width + hGap
                }
                y += rowHeight + vGap
            }
        }
    }
}

class SelectionGroupScope(rowScope: RowScope) : RowScope by rowScope

@Composable
fun SelectionGroupItem(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = SelectionGroupDefaults.shape(selected),
    colors: SelectionGroupItemColors = SelectionGroupDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val containerColor by animateColorAsState(colors.containerColor(enabled, selected))
    val contentColor by animateColorAsState(colors.contentColor(enabled, selected))

    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 32.dp).widthIn(min = 56.dp).padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { content.invoke(this) }
        }
    }
}

@Composable
fun SelectionGroupScope.SelectionGroupItem(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = SelectionGroupDefaults.shape(selected),
    colors: SelectionGroupItemColors = SelectionGroupDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    com.junkfood.seal.ui.component.SelectionGroupItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = colors,
        interactionSource = interactionSource,
        contentPadding = contentPadding,
        content = content,
    )
}

object SelectionGroupDefaults {

    @Composable
    fun shape(selected: Boolean): Shape {
        val animatedRoundedCorner by
            animateDpAsState(
                if (selected) 28.dp else 12.dp,
                label = "itemShape",
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            )
        return RoundedCornerShape(animatedRoundedCorner)
    }

    @Composable
    fun colors(
        activeContainerColor: Color = Color.Unspecified,
        activeContentColor: Color = Color.Unspecified,
        inactiveContainerColor: Color = Color.Unspecified,
        inactiveContentColor: Color = Color.Unspecified,
        disabledActiveContainerColor: Color = Color.Unspecified,
        disabledActiveContentColor: Color = Color.Unspecified,
        disabledInactiveContainerColor: Color = Color.Unspecified,
        disabledInactiveContentColor: Color = Color.Unspecified,
    ): SelectionGroupItemColors {
        return defaultSelectionGroupItemColors.run {
            copy(
                activeContainerColor =
                    activeContainerColor.takeOrElse { this.activeContainerColor },
                activeContentColor = activeContentColor.takeOrElse { this.activeContentColor },
                inactiveContainerColor =
                    inactiveContainerColor.takeOrElse { this.inactiveContainerColor },
                inactiveContentColor =
                    inactiveContentColor.takeOrElse { this.inactiveContentColor },
                disabledActiveContainerColor =
                    disabledActiveContainerColor.takeOrElse { this.disabledActiveContainerColor },
                disabledActiveContentColor =
                    disabledActiveContentColor.takeOrElse { this.disabledActiveContentColor },
                disabledInactiveContainerColor =
                    disabledInactiveContainerColor.takeOrElse {
                        this.disabledInactiveContainerColor
                    },
                disabledInactiveContentColor =
                    disabledInactiveContentColor.takeOrElse { this.disabledInactiveContentColor },
            )
        }
    }

    private val defaultSelectionGroupItemColors: SelectionGroupItemColors
        @Composable
        @ReadOnlyComposable
        get() {
            val colorScheme = MaterialTheme.colorScheme
            val fixedColorRoles = LocalFixedColorRoles.current
            return SelectionGroupItemColors(
                activeContainerColor = fixedColorRoles.primaryFixed,
                activeContentColor = fixedColorRoles.onPrimaryFixed,
                inactiveContainerColor = colorScheme.surfaceContainer,
                inactiveContentColor = colorScheme.onSurface,
                disabledActiveContainerColor = colorScheme.onSurface.copy(alpha = 0.12f),
                disabledActiveContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                disabledInactiveContainerColor = colorScheme.onSurface.copy(alpha = 0.12f),
                disabledInactiveContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
            )
        }
}

@Immutable
data class SelectionGroupItemColors(
    val activeContainerColor: Color,
    val activeContentColor: Color,
    val inactiveContainerColor: Color,
    val inactiveContentColor: Color,
    val disabledActiveContainerColor: Color,
    val disabledActiveContentColor: Color,
    val disabledInactiveContainerColor: Color,
    val disabledInactiveContentColor: Color,
) {

    @Stable
    internal fun contentColor(enabled: Boolean, checked: Boolean): Color {
        return when {
            enabled && checked -> activeContentColor
            enabled && !checked -> inactiveContentColor
            !enabled && checked -> disabledActiveContentColor
            else -> disabledInactiveContentColor
        }
    }

    @Stable
    internal fun containerColor(enabled: Boolean, active: Boolean): Color {
        return when {
            enabled && active -> activeContainerColor
            enabled && !active -> inactiveContainerColor
            !enabled && active -> disabledActiveContainerColor
            else -> disabledInactiveContainerColor
        }
    }
}

@Preview
@Composable
private fun Preview() {
    SealTheme {
        Surface {
            var selected by remember { mutableIntStateOf(0) }
            val itemSet = setOf("All", "Downloaded", "Canceled", "Finished")
            SelectionGroupRow {
                itemSet.forEachIndexed { index, s ->
                    SelectionGroupItem(
                        selected = selected == index,
                        onClick = { selected = index },
                    ) {
                        Text(s, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
