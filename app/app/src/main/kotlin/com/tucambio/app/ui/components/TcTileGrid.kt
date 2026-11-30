package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tucambio.app.ui.theme.*

class TcTileGridScope(private val columns: Int) {
    private val _tiles = mutableListOf<TileDef>()
    val tiles: List<TileDef> get() = _tiles

    fun clear() { _tiles.clear() }

    fun tile(span: Int = 1, content: @Composable () -> Unit) {
        _tiles.add(TileDef(span.coerceIn(1, columns), content))
    }

    data class TileDef(val span: Int, val content: @Composable () -> Unit)
}

@Composable
fun TcTileGrid(
    modifier: Modifier = Modifier,
    columns: Int = 2,
    content: TcTileGridScope.() -> Unit,
) {
    val scope = remember { TcTileGridScope(columns) }
    scope.clear()
    scope.content()

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TcSpacing.MD),
    ) {
        val rows = buildTileRows(scope.tiles, columns)
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(TcComponentTokens.TileGrid.Gap),
            ) {
                row.forEach { tileDef ->
                    Box(
                        modifier = Modifier
                            .weight(tileDef.span.toFloat())
                            .fillMaxHeight(),
                    ) {
                        tileDef.content()
                    }
                }
            }
        }
    }
}

private fun buildTileRows(
    tiles: List<TcTileGridScope.TileDef>,
    columns: Int,
): List<List<TcTileGridScope.TileDef>> {
    val rows = mutableListOf<List<TcTileGridScope.TileDef>>()
    var i = 0
    while (i < tiles.size) {
        var currentSpan = 0
        val row = mutableListOf<TcTileGridScope.TileDef>()
        while (i < tiles.size) {
            val tile = tiles[i]
            if (tile.span > columns - currentSpan && currentSpan > 0) break
            val span = tile.span.coerceAtMost(columns - currentSpan)
            row.add(TcTileGridScope.TileDef(span, tile.content))
            currentSpan += span
            i++
            if (currentSpan >= columns) break
        }
        rows.add(row)
    }
    return rows
}
