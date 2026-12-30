package com.smartisan.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.smartisan.music.R

/** 左上角汉堡按钮（首页/我的共用，打开 shell 层抽屉）。24 网格三横线，描边 2/24。 */
@Composable
internal fun MenuButton(
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.mine_menu)
    Box(
        modifier
            .size(44.dp)
            .semantics { contentDescription = description }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val grid = iconGrid()
            listOf(7f, 12f, 17f).forEach { cy ->
                gridLine(grid, 4f, cy, 20f, cy, color, 2f)
            }
        }
    }
}

/** 线条搜索按钮（与汉堡同尺寸，保证顶部触摸区；与 DetailIcon.Search 同几何）。 */
@Composable
internal fun SearchIconButton(
    color: Color,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(44.dp)
            .semantics { contentDescription = description }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val grid = iconGrid()
            gridCircle(grid, 10.5f, 10.5f, 6.2f, color, widthUnits = 1.65f)
            gridLine(grid, 15.2f, 15.2f, 20f, 20f, color, 2f)
        }
    }
}
