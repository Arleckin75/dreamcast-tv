package com.dreamcast.nativeapp.ui

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material 3 Expressive for the TV: the shapes, type and springs shared by the screens. TV
 * Material has no expressive components, so the buttons and cards apply these themselves.
 */
internal object Expressive {
    val CoverShape = RoundedCornerShape(20.dp)
    val PosterShape = RoundedCornerShape(28.dp)
    val ContainerRadius = 24.dp
    val ContainerShape = RoundedCornerShape(ContainerRadius)
    val PanelRadius = 32.dp
    val PanelShape = RoundedCornerShape(PanelRadius)

    /** Button corners: a pill at rest, squarer with focus, squarer still while pressed. */
    val RestRadius = 28.dp
    val FocusRadius = 14.dp
    val PressedRadius = 8.dp

    /** For size and shape: overshoots a little before it settles. */
    fun <T> spatialSpring() = spring<T>(dampingRatio = 0.55f, stiffness = 450f)

    /** Used by dialogs (extraLarge) and text fields (extraSmall). */
    val Shapes =
        Shapes(
            extraSmall = RoundedCornerShape(16.dp),
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(20.dp),
            large = ContainerShape,
            extraLarge = PanelShape,
        )

    /** Emphasized headings. */
    val Typography =
        Typography().run {
            fun TextStyle.emphasized() = copy(fontWeight = FontWeight.ExtraBold)
            copy(
                headlineLarge = headlineLarge.emphasized(),
                headlineMedium = headlineMedium.emphasized(),
                headlineSmall = headlineSmall.emphasized(),
                titleLarge = titleLarge.emphasized(),
            )
        }
}

/** A short fact about a release: year, type, studio. */
@Composable
internal fun ExpressiveChip(text: String, container: Color, strong: Boolean = false) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.Medium,
        maxLines = 1,
        modifier =
            Modifier.background(container, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}
