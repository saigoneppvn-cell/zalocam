package com.yaahua.vcam.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Ambient liquid backdrop with soft radial light orbs so translucent glass cards
 * exhibit authentic refraction-like depth in both Light and Dark modes.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val apple = LocalAppleColors.current
    val baseColor = MaterialTheme.colorScheme.background
    val useRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useRealBlur) Modifier.blur(64.dp, BlurredEdgeTreatment.Unbounded) else Modifier)
        ) {
            val w = size.width
            val h = size.height

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(apple.orbBlue, Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.08f),
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = Offset(w * 0.12f, h * 0.08f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(apple.orbTeal, Color.Transparent),
                    center = Offset(w * 0.92f, h * 0.30f),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.92f, h * 0.30f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(apple.orbIndigo, Color.Transparent),
                    center = Offset(w * 0.35f, h * 0.90f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.35f, h * 0.90f)
            )
        }

        content()
    }
}

/**
 * Applies a Liquid Glass translucent fill, specular gradient rim, and soft ambient shadow.
 * Keeps foreground text/icons sharp and unblurred across all Android versions (minSdk 21+).
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(24.dp),
    tintColor: Color? = null,
    subtle: Boolean = false,
    elevation: Dp = 8.dp
): Modifier {
    val apple = LocalAppleColors.current
    val baseFill = tintColor ?: if (subtle) apple.glassFillSubtle else apple.glassFill
    val highlightTop = if (apple.isDark) Color(0x14FFFFFF) else Color(0x66FFFFFF)

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            apple.glassBorderTop,
            apple.glassBorderBottom.copy(alpha = apple.glassBorderBottom.alpha * 0.6f),
            apple.glassBorderBottom
        )
    )

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (apple.isDark) 0.45f else 0.08f),
            spotColor = Color.Black.copy(alpha = if (apple.isDark) 0.50f else 0.10f)
        )
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    baseFill,
                    baseFill.copy(alpha = (baseFill.alpha * 0.90f).coerceIn(0f, 1f))
                )
            )
        )
        .background(
            brush = Brush.linearGradient(
                colors = listOf(highlightTop, Color.Transparent),
                start = Offset.Zero,
                end = Offset(0f, 220f)
            )
        )
        .border(width = 1.dp, brush = borderBrush, shape = shape)
}

/**
 * Apple-style rounded squircle icon container used in Settings rows, Status rows, and Cards.
 */
@Composable
fun AppleIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentDescription: String? = null,
    size: Dp = 30.dp,
    iconSize: Dp = 18.dp,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        containerColor.copy(alpha = 0.92f),
                        containerColor
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Minimal iOS-style toggle switch with Apple System Green active track and crisp white thumb.
 */
@Composable
fun AppleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val apple = LocalAppleColors.current
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> apple.green
            apple.isDark -> Color(0x52787880)
            else -> Color(0x29787880)
        },
        label = "appleSwitchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "appleSwitchThumb"
    )

    Box(
        modifier = modifier
            .width(50.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(if (enabled) trackColor else trackColor.copy(alpha = 0.5f))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(26.dp)
                .shadow(elevation = 3.dp, shape = CircleShape, ambientColor = Color.Black.copy(0.2f), spotColor = Color.Black.copy(0.2f))
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/**
 * Apple Liquid Glass Segmented Control (2+ options with sliding capsule indicator).
 */
@Composable
fun LiquidSegmentedControl(
    options: List<Pair<String, ImageVector?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val apple = LocalAppleColors.current
    val trackShape = CircleShape
    val trackColor = if (apple.isDark) Color(0x5C3A3A3C) else Color(0x1F767680)
    val pillColor = if (apple.isDark) Color(0xCC636366) else Color(0xF5FFFFFF)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(trackShape)
            .background(trackColor)
            .border(
                width = 0.75.dp,
                color = if (apple.isDark) Color(0x26FFFFFF) else Color(0x59FFFFFF),
                shape = trackShape
            )
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, (label, icon) ->
            val isSelected = index == selectedIndex
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) apple.label else apple.secondaryLabel,
                label = "segmentText"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (isSelected) {
                            Modifier
                                .shadow(
                                    elevation = 4.dp,
                                    shape = CircleShape,
                                    ambientColor = Color.Black.copy(alpha = 0.14f),
                                    spotColor = Color.Black.copy(alpha = 0.14f)
                                )
                                .clip(CircleShape)
                                .background(pillColor)
                                .border(
                                    width = 0.5.dp,
                                    color = apple.glassBorderTop.copy(alpha = 0.65f),
                                    shape = CircleShape
                                )
                        } else {
                            Modifier.clip(CircleShape)
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
