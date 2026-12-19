/*
 * Copyright (C) 2026 Paranoid Android
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.launcher3.deviceprofile

import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.R
import com.android.launcher3.Utilities.calculateTextHeight
import com.android.launcher3.Utilities.getIconSizeWithOverlap
import com.android.launcher3.Utilities.getIconVisibleSizePx
import com.android.launcher3.Utilities.getNormalizedIconDrawablePadding
import com.android.launcher3.Utilities.pxFromSp
import com.android.launcher3.deviceprofile.WorkspaceProfile.Factory.calculateCellSize
import com.android.launcher3.deviceprofile.WorkspaceProfile.Factory.calculateHotseatBarSizePx
import com.android.launcher3.deviceprofile.WorkspaceProfile.Factory.insetPadding
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.INDEX_DEFAULT
import com.android.launcher3.testing.shared.ResourceUtils.pxFromDp
import com.android.launcher3.testing.shared.ResourceUtils.roundPxValueFromFloat
import kotlin.math.max
import kotlin.math.min

/**
 * Layout of the grids with isResponsive="false": icon and text sizes come from the display option,
 * and the cells evenly split the space left by the hotseat and the paddings.
 *
 * Overrides the profiles calculated from the responsive specs.
 */
class NonResponsiveProfile(
    private val context: Context,
    private val inv: InvariantDeviceProfile,
    private val typeIndex: Int,
    private val deviceProperties: DeviceProperties,
) {
    private val res = context.resources
    private val metrics = res.displayMetrics
    private val isVertical = deviceProperties.isVerticalBarLayout

    private val iconDrawablePadding: Int =
        context.obtainStyledAttributes(inv.cellStyle, R.styleable.CellStyle).run {
            getDimensionPixelSize(R.styleable.CellStyle_iconDrawablePadding, 0).also { recycle() }
        }

    fun overrideHotseat(profile: HotseatProfileInitialValues): HotseatProfileInitialValues {
        if (!isVertical) return profile
        return profile.copy(
            barEdgePaddingPx =
                res.getDimensionPixelSize(R.dimen.workspace_page_indicator_height),
            barWorkspaceSpacePx =
                res.getDimensionPixelSize(R.dimen.dynamic_grid_hotseat_side_padding),
            barBottomSpacePx = 0,
        )
    }

    fun overrideWorkspace(
        profile: WorkspaceProfile,
        hotseat: HotseatProfileInitialValues,
    ): WorkspaceProfile {
        val unscaled = layoutWorkspace(profile, hotseat, scale = 1f)
        val maxHeight =
            deviceProperties.availableHeightPx - unscaled.getTotalWorkspacePadding().y
        val scale = maxHeight / unscaled.cellLayoutHeightSpecification.toFloat()
        val workspace = if (scale < 1f) layoutWorkspace(profile, hotseat, scale) else unscaled

        val cellLayoutPadding =
            if (deviceProperties.isTwoPanels) 0
            else res.getDimensionPixelSize(R.dimen.cell_layout_padding)
        return workspace.withPadding(hotseat, cellLayoutPadding)
    }

    private fun layoutWorkspace(
        profile: WorkspaceProfile,
        hotseat: HotseatProfileInitialValues,
        scale: Float,
    ): WorkspaceProfile {
        val iconSize = max(1, pxFromDp(inv.iconSize[typeIndex], metrics))
        val textSize = pxFromSp(inv.iconTextSize[typeIndex], metrics)
        val textHeight = calculateTextHeight(textSize.toFloat())
        // Icon scale should never exceed 1, otherwise pixellation may occur.
        val iconScale = min(1f, scale)
        var drawablePadding =
            (getNormalizedIconDrawablePadding(iconSize, iconDrawablePadding) * iconScale).toInt()
        val cellWidth = iconSize + drawablePadding
        var cellHeight = getIconSizeWithOverlap(iconSize) + drawablePadding + textHeight

        val cellPaddingY =
            (deviceProperties.availableHeightPx / inv.numRows - cellHeight) / 2
        if (
            drawablePadding > cellPaddingY &&
                !isVertical &&
                !deviceProperties.deviceConfiguration.isExternalDisplay
        ) {
            // Ensures that the label is closer to its corresponding icon.
            cellHeight -= drawablePadding - cellPaddingY
            drawablePadding = cellPaddingY
        }

        val margin =
            if (isVertical) 0
            else res.getDimensionPixelSize(R.dimen.dynamic_grid_left_right_margin)
        val workspace =
            profile
                .copy(
                    iconScale = iconScale,
                    iconSizePx = iconSize,
                    iconTextSizePx = textSize,
                    iconDrawablePaddingPx = drawablePadding,
                    iconDrawablePaddingOriginalPx = iconDrawablePadding,
                    cellScaleToFit = scale,
                    cellWidthPx = cellWidth,
                    cellHeightPx = cellHeight,
                    cellLayoutBorderSpacePx = Point(),
                    cellYPaddingPx = -1,
                    maxIconTextLineCount = 1,
                    iconCenterVertically = false,
                    desiredWorkspaceHorizontalMarginPx = margin,
                    desiredWorkspaceHorizontalMarginOriginalPx = margin,
                    workspaceTopPadding = 0,
                    workspaceBottomPadding = 0,
                    cellLayoutHeightSpecification = cellHeight * inv.numRows,
                    cellLayoutWidthSpecification =
                        cellWidth * inv.numColumns * profile.panelCount,
                    isItemsLabelHidden = false,
                    scale = scale,
                    widgetPadding = Rect(),
                )
                .withPadding(hotseat, cellLayoutPadding = 0)

        val labelSpace = workspace.cellSize.y - iconSize - drawablePadding - textHeight
        if (!isVertical || labelSpace >= textHeight) return workspace
        // Hide the labels when they don't fit in landscape
        val iconOnlyHeight = getIconSizeWithOverlap(iconSize)
        return workspace.copy(
            iconTextSizePx = 0,
            iconDrawablePaddingPx = 0,
            maxIconTextLineCount = 0,
            cellHeightPx = iconOnlyHeight,
            cellLayoutHeightSpecification = iconOnlyHeight * inv.numRows,
            isItemsLabelHidden = true,
        )
    }

    private fun WorkspaceProfile.withPadding(
        hotseat: HotseatProfileInitialValues,
        cellLayoutPadding: Int,
    ): WorkspaceProfile {
        val hotseatBarSize =
            calculateHotseatBarSizePx(
                iconSizePx = iconSizePx,
                isVerticalLayout = isVertical,
                hotseatProfile = hotseat,
                hotseatBarBottomSpacePx = hotseat.barBottomSpacePx,
                hotseatQsbSpace = hotseat.qsbSpace,
                isQsbInline = false,
            )
        val edge = hotseat.barEdgePaddingPx
        val margin = desiredWorkspaceHorizontalMarginPx
        val total =
            when {
                !isVertical ->
                    Rect(
                        margin,
                        edgeMarginPx,
                        margin,
                        hotseatBarSize - deviceProperties.insets.bottom +
                            workspacePageIndicatorHeight - workspacePageIndicatorOverlapWorkspace,
                    )
                deviceProperties.isSeascape(inv) -> Rect(hotseatBarSize, 0, edge, edgeMarginPx)
                else -> Rect(edge, 0, hotseatBarSize, edgeMarginPx)
            }
        val (workspacePadding, cellLayoutPaddingPx) =
            insetPadding(
                total,
                Rect(cellLayoutPadding, cellLayoutPadding, cellLayoutPadding, cellLayoutPadding),
            )
        val padded =
            copy(workspacePadding = workspacePadding, cellLayoutPaddingPx = cellLayoutPaddingPx)
        return padded.copy(
            cellSize =
                calculateCellSize(
                    cellLayoutBorderSpacePx = cellLayoutBorderSpacePx,
                    panelCount = panelCount,
                    deviceProperties = deviceProperties,
                    numColumns = inv.numColumns,
                    numRows = inv.numRows,
                    cellLayoutPadding = cellLayoutPaddingPx,
                    totalWorkspacePadding = padded.getTotalWorkspacePadding(),
                )
        )
    }

    fun overrideAllApps(profile: AllAppsProfile, workspace: WorkspaceProfile): AllAppsProfile {
        val scale = workspace.scale
        val borderSpace =
            roundPxValueFromFloat(res.getDimension(R.dimen.all_apps_cell_border_space) * scale)
        val iconSize = max(1, pxFromDp(inv.allAppsIconSize, metrics, scale))
        val drawablePadding = res.getDimensionPixelSize(R.dimen.all_apps_icon_drawable_padding)
        val cellWidth = iconSize + 2 * drawablePadding
        val horizontalPadding =
            if (deviceProperties.isLargeScreen) {
                context.obtainStyledAttributes(inv.allAppsStyle, R.styleable.AllAppsStyle).run {
                    getDimensionPixelSize(R.styleable.AllAppsStyle_horizontalPadding, 0)
                        .also { recycle() }
                }
            } else {
                val cellLayoutPadding = workspace.cellLayoutPaddingPx
                max(
                    0,
                    workspace.desiredWorkspaceHorizontalMarginPx +
                        (cellLayoutPadding.left + cellLayoutPadding.right) / 2 - borderSpace / 2,
                )
            }
        val numColumns = profile.numShownAllAppsColumns
        val usedWidth =
            cellWidth * numColumns + borderSpace * (numColumns - 1) + 2 * horizontalPadding

        val allApps =
            profile.copy(
                borderSpacePx = Point(borderSpace, borderSpace),
                // AllApps cells don't have real space between cells,
                // so we add the border space to the cell height
                cellHeightPx =
                    res.getDimensionPixelSize(R.dimen.all_apps_cell_height) + borderSpace,
                iconSizePx = iconSize,
                iconTextSizePx =
                    (pxFromSp(inv.iconTextSize[INDEX_DEFAULT], metrics) * scale).toInt().toFloat(),
                iconDrawablePaddingPx = drawablePadding,
                maxAllAppsTextLineCount = 1,
                cellWidthPx = cellWidth,
                leftRightMargin =
                    if (deviceProperties.isLargeScreen)
                        max(1, (deviceProperties.availableWidthPx - usedWidth) / 2)
                    else 0,
                padding = Rect(horizontalPadding, profile.padding.top, horizontalPadding, 0),
            )
        return if (workspace.isItemsLabelHidden) AllAppsProfile.autoResizeAllAppsCells(allApps)
        else allApps
    }

    fun overrideFolder(profile: FolderProfile, workspace: WorkspaceProfile): FolderProfile {
        val folder = layoutFolder(profile, scale = 1f)

        // For usability we can't have the folder use the whole width of the screen
        val workspacePadding = workspace.getTotalWorkspacePadding()
        val usedHeight =
            folder.cellHeightPx * folder.numRows + folder.footerHeightPx + folder.contentPaddingTop
        val usedWidth =
            folder.cellWidthPx * folder.numColumns + folder.contentPaddingLeftRight * 2
        val scale =
            min(
                (deviceProperties.availableWidthPx - workspacePadding.x) / usedWidth.toFloat(),
                (deviceProperties.availableHeightPx - workspacePadding.y) / usedHeight.toFloat(),
            )
        return if (scale < 1f) layoutFolder(profile, scale) else folder
    }

    private fun layoutFolder(profile: FolderProfile, scale: Float): FolderProfile {
        fun scaled(dimen: Int) = res.getDimensionPixelSize(dimen) * scale

        val iconSize = max(1, pxFromDp(inv.iconSize[typeIndex], metrics, scale))
        val textSize = pxFromSp(inv.iconTextSize[typeIndex], metrics, scale)
        val textHeight = calculateTextHeight(textSize.toFloat())
        val cellHeight =
            iconSize + 2 * scaled(R.dimen.folder_cell_y_padding).toInt() + textHeight
        val minLabelTextSize = pxFromSp(FolderProfile.MIN_FOLDER_TEXT_SIZE_SP, metrics, scale)
        return profile.copy(
            labelTextSizePx =
                max(minLabelTextSize, (textSize * profile.labelTextScale).toInt()),
            childIconSizePx = iconSize,
            childTextSizePx = textSize,
            maxChildTextLineCount = 1,
            childDrawablePaddingPx =
                max(
                    0,
                    (cellHeight - iconSize - textHeight) / 3 -
                        (iconSize - getIconVisibleSizePx(iconSize)) / 2,
                ),
            cellLayoutBorderSpacePx = Point(),
            contentPaddingLeftRight =
                res.getDimensionPixelSize(R.dimen.folder_content_padding_left_right),
            contentPaddingTop =
                roundPxValueFromFloat(scaled(R.dimen.folder_top_padding_default)),
            footerHeightPx = roundPxValueFromFloat(scaled(R.dimen.folder_footer_height_default)),
            cellWidthPx = iconSize + 2 * scaled(R.dimen.folder_cell_x_padding).toInt(),
            cellHeightPx = cellHeight,
        )
    }
}
