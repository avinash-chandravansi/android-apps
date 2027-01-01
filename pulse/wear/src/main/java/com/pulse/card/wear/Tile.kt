package com.pulse.card.wear

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

/** The most important thing right now, one swipe from the watch face. Tap to open the app. */
class PulseTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> = scope.future {
        Store.refresh(this@PulseTile)
        val st = Store.state.value
        val top = st.slides.firstOrNull { it.kind != "greeting" } ?: st.slides.firstOrNull()
        TileBuilders.Tile.Builder()
            .setResourcesVersion("1")
            .setFreshnessIntervalMillis(15 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(top, st.actions.size)))
            .build()
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        scope.future { ResourceBuilders.Resources.Builder().setVersion("1").build() }

    private fun text(t: String, size: Float, color: Int, lines: Int, bold: Boolean = false) = LayoutElementBuilders.Text.Builder()
        .setText(t).setMaxLines(lines).setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
            .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL).build())
        .build()

    private fun layout(s: WSlide?, actions: Int): LayoutElementBuilders.LayoutElement {
        val open = ModifiersBuilders.Clickable.Builder().setId("open").setOnClick(
            ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name).build()).build()).build()
        val col = LayoutElementBuilders.Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        if (s == null) {
            col.addContent(text("Tommy", 18f, 0xFF6BE3A6.toInt(), 1, true))
            col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f)).build())
            col.addContent(text("Open on your phone to sync", 12f, 0xFF9AA39F.toInt(), 2))
        } else {
            col.addContent(text(s.eyebrow.uppercase(), 11f, s.accent, 1, true))
            col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f)).build())
            col.addContent(text(s.title, 16f, 0xFFF2F2F2.toInt(), 1, true))
            col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            col.addContent(text(s.text, 13f, s.fgVar, 3))
            if (actions > 0) {
                col.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(8f)).build())
                col.addContent(text("$actions open action${if (actions == 1) "" else "s"}", 11f, 0xFF6BE3A6.toInt(), 1))
            }
        }
        return LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER).setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(open)
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF000000.toInt())).build())
                .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(26f)).build()).build())
            .addContent(col.build()).build()
    }

    companion object {
        fun refresh(c: Context) { runCatching { getUpdater(c).requestUpdate(PulseTile::class.java) } }
    }
}
