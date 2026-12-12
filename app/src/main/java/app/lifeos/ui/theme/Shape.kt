package app.lifeos.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object LifeOsDimens {
    val ScreenHorizontalPadding = 16.dp
    val GroupedCardGap = 4.dp
    val SectionGap = 16.dp
    val OuterCornerRadius = 16.dp
    val InnerCornerRadius = 6.dp
    val StandaloneCardRadius = 16.dp
    val HairlineBorderWidth = 1.dp
    val BottomNavHeight = 72.dp
    val GlanceCardPadding = 16.dp
    val ListTileHorizontalPadding = 16.dp
    val ListTileVerticalPadding = 12.dp
}

object LifeOsGroupedShapes {
    val OledCard = RoundedCornerShape(LifeOsDimens.OuterCornerRadius)
    val OledPill = RoundedCornerShape(50)
    val OledChip = RoundedCornerShape(10.dp)

    val Standalone = RoundedCornerShape(LifeOsDimens.StandaloneCardRadius)
    val SingleItem = RoundedCornerShape(LifeOsDimens.OuterCornerRadius)

    val VerticalTop = RoundedCornerShape(
        topStart = LifeOsDimens.OuterCornerRadius,
        topEnd = LifeOsDimens.OuterCornerRadius,
        bottomStart = LifeOsDimens.InnerCornerRadius,
        bottomEnd = LifeOsDimens.InnerCornerRadius
    )
    val VerticalMiddle = RoundedCornerShape(LifeOsDimens.InnerCornerRadius)
    val VerticalBottom = RoundedCornerShape(
        topStart = LifeOsDimens.InnerCornerRadius,
        topEnd = LifeOsDimens.InnerCornerRadius,
        bottomStart = LifeOsDimens.OuterCornerRadius,
        bottomEnd = LifeOsDimens.OuterCornerRadius
    )

    val GridTopLeft = RoundedCornerShape(
        topStart = LifeOsDimens.OuterCornerRadius,
        topEnd = LifeOsDimens.InnerCornerRadius,
        bottomStart = LifeOsDimens.InnerCornerRadius,
        bottomEnd = LifeOsDimens.InnerCornerRadius
    )
    val GridTopRight = RoundedCornerShape(
        topStart = LifeOsDimens.InnerCornerRadius,
        topEnd = LifeOsDimens.OuterCornerRadius,
        bottomStart = LifeOsDimens.InnerCornerRadius,
        bottomEnd = LifeOsDimens.InnerCornerRadius
    )
    val GridBottomLeft = RoundedCornerShape(
        topStart = LifeOsDimens.InnerCornerRadius,
        topEnd = LifeOsDimens.InnerCornerRadius,
        bottomStart = LifeOsDimens.OuterCornerRadius,
        bottomEnd = LifeOsDimens.InnerCornerRadius
    )
    val GridBottomRight = RoundedCornerShape(
        topStart = LifeOsDimens.InnerCornerRadius,
        topEnd = LifeOsDimens.InnerCornerRadius,
        bottomStart = LifeOsDimens.InnerCornerRadius,
        bottomEnd = LifeOsDimens.OuterCornerRadius
    )
}

val LifeOsShapes = Shapes(
    extraSmall = RoundedCornerShape(LifeOsDimens.InnerCornerRadius),
    small = RoundedCornerShape(10.dp),
    medium = LifeOsGroupedShapes.Standalone,
    large = LifeOsGroupedShapes.SingleItem,
    extraLarge = RoundedCornerShape(20.dp)
)
