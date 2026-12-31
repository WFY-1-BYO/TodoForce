package com.todoforce.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.ui.motion.SnappyTokens
import com.todoforce.app.ui.theme.Teal
import kotlinx.coroutines.launch

/**
 * V2.6 底部 Dock（手机端 4 Tab）：
 * - 选中胶囊：浅底 #E4ECE8、高 30、圆角 15、宽 = 项宽 − 16，translateX 走 Snappy 340ms 弹簧；
 * - 新图标 scale 0.90→1 同弹簧；旧图标保持 1；
 * - 图标/文字颜色按 clamp 进度线性插值，不跟着过冲；
 * - 连续点击从当前值续接，不跳回起点；
 * - reduced（prefers-reduced-motion）：直接到位，仅保留颜色/透明度。
 */
@Composable
internal fun DockBar(
    current: Tab,
    onSelect: (Tab) -> Unit,
    reduced: Boolean,
    modifier: Modifier = Modifier,
) {
    val tabs = Tab.entries
    val currentIndex = tabs.indexOf(current).coerceAtLeast(0)
    val position = remember { Animatable(currentIndex.toFloat()) }
    val progress = remember {
        tabs.map { tab -> Animatable(if (tab == current) 1f else 0f) }
    }
    // 图标 scale 进度：0 = 新选中起点 0.90，1 = 常态 1；旧图标从当前值平滑回 1
    val iconProgress = remember { tabs.map { Animatable(1f) } }

    LaunchedEffect(currentIndex, reduced) {
        if (reduced) {
            position.snapTo(currentIndex.toFloat())
            progress.forEachIndexed { index, anim ->
                anim.snapTo(if (index == currentIndex) 1f else 0f)
            }
            iconProgress.forEach { it.snapTo(1f) }
        } else {
            launch { position.animateTo(currentIndex.toFloat(), SnappyTokens.dockSpring) }
            progress.forEachIndexed { index, anim ->
                launch {
                    anim.animateTo(
                        targetValue = if (index == currentIndex) 1f else 0f,
                        animationSpec = SnappyTokens.dockSpring,
                    )
                }
            }
            iconProgress.forEachIndexed { index, anim ->
                launch {
                    if (index == currentIndex) {
                        // 仅当图标静止在 1 时才从 0.90 起步；若上次动画未结束则从当前值续接
                        if (anim.value >= 0.999f) anim.snapTo(0f)
                        anim.animateTo(1f, SnappyTokens.dockSpring)
                    } else if (anim.value < 0.999f) {
                        anim.animateTo(1f, SnappyTokens.dockSpring)
                    }
                }
            }
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
            .height(64.dp)
            .testTag("dock_bar"),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val itemWidth = maxWidth / tabs.size
            val unselected = MaterialTheme.colorScheme.onSurfaceVariant

            Box(
                Modifier
                    .offset {
                        IntOffset(
                            x = with(density) { (itemWidth * position.value + 8.dp).roundToPx() },
                            y = with(density) { 6.dp.roundToPx() },
                        )
                    }
                    .width(itemWidth - 16.dp)
                    .height(30.dp)
                    .background(Color(0xFFE4ECE8), RoundedCornerShape(15.dp))
                    .testTag("dock_indicator"),
            )

            Row(Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, tab ->
                    val selected = tab == current
                    val p = progress[index].value
                    val color = lerp(unselected, Teal, SnappyTokens.colorProgress(p))
                    val iconScale = SnappyTokens.dockIconScale(iconProgress[index].value, reduced)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelect(tab) }
                            .testTag("dock_item_${tab.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Box(
                            Modifier.height(30.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = color,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            fontSize = 10.sp,
                            color = color,
                        )
                    }
                }
            }
        }
    }
}
