package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*

/**
 * Columna de `TcDataTable` (ADR-034). `sortValue` habilita ordenación
 * ascendente/descendente al tocar el encabezado.
 */
class TcColumn<T>(
    val title: String,
    val cell: @Composable (T) -> Unit,
    val weight: Float = 1f,
    /** Extractor del valor ordenable; `null` = columna no ordenable. */
    val sortValue: ((T) -> Comparable<Any>?)? = null,
)

/**
 * Data table Carbon (ADR-034): densa, ordenable y con selección
 * opcional. Filas con borde inferior sutil, encabezado helper-text con
 * indicador de orden, estado vacío centrado. Sin elevación ni ripple.
 */
@Composable
fun <T> TcDataTable(
    columns: List<TcColumn<T>>,
    rows: List<T>,
    rowKey: (T) -> Any,
    modifier: Modifier = Modifier,
    selected: Set<Any>? = null,
    onSelectionChange: ((Set<Any>) -> Unit)? = null,
    onRowClick: ((T) -> Unit)? = null,
    emptyText: String? = null,
) {
    var sortColumn by remember { mutableStateOf<Int?>(null) }
    var sortAscending by remember { mutableStateOf(true) }

    val sortedRows = remember(rows, sortColumn, sortAscending) {
        val idx = sortColumn
        if (idx == null) rows
        else {
            @Suppress("UNCHECKED_CAST")
            val key = columns[idx].sortValue
            if (key == null) rows
            else rows.sortedWith { a, b ->
                val va = key(a); val vb = key(b)
                when {
                    va == null && vb == null -> 0
                    va == null -> 1
                    vb == null -> -1
                    else -> va.compareTo(vb)
                } * if (sortAscending) 1 else -1
            }
        }
    }

    if (sortedRows.isEmpty() && emptyText != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .border(BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle))
                .padding(TcSpacing.Space06),
            contentAlignment = Alignment.Center,
        ) {
            Text(emptyText, style = TcTypography.BodyLarge, color = TcColor.TextSecondary)
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Encabezado
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TcColor.SuperficieSecundaria)
                .border(BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle)),
        ) {
            if (onSelectionChange != null) {
                Box(Modifier.size(TcSpacing.TouchTarget), contentAlignment = Alignment.Center) {
                    Text("", style = TcTypography.LabelSmall)
                }
            }
            columns.forEachIndexed { index, col ->
                val sortable = col.sortValue != null
                Row(
                    modifier = Modifier
                        .weight(col.weight)
                        .heightIn(min = TcSpacing.ControlLarge)
                        .clickable(
                            enabled = sortable,
                            role = Role.Button,
                            onClick = {
                                if (sortColumn == index) sortAscending = !sortAscending
                                else { sortColumn = index; sortAscending = true }
                            },
                        )
                        .padding(horizontal = TcSpacing.SM),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
                ) {
                    Text(
                        col.title,
                        style = TcTypography.LabelSmall,
                        color = TcColor.TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    if (sortable && sortColumn == index) {
                        Icon(
                            if (sortAscending) TcIcons.ChevronUp else TcIcons.ChevronDown,
                            contentDescription = null,
                            tint = TcColor.PrimaryAction,
                            modifier = Modifier.size(TcIcons.Sm),
                        )
                    }
                }
            }
        }

        LazyColumn {
            items(sortedRows, key = rowKey) { row ->
                val isSelected = selected?.contains(rowKey(row)) == true
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TcSpacing.ControlLarge)
                        .background(
                            if (isSelected) TcColor.PrimaryActionContainer
                            else TcColor.SuperficiePrimaria,
                        )
                        .border(
                            BorderStroke(TcBorders.BorderHairline, TcColor.BorderSubtle),
                        )
                        .then(
                            if (onRowClick != null) {
                                Modifier.clickable(role = Role.Button) { onRowClick(row) }
                            } else Modifier,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onSelectionChange != null) {
                        val key = rowKey(row)
                        Box(
                            modifier = Modifier
                                .size(TcSpacing.TouchTarget)
                                .clickable(role = Role.Checkbox) {
                                    val next = if (key in (selected ?: emptySet())) {
                                        (selected ?: emptySet()) - key
                                    } else {
                                        (selected ?: emptySet()) + key
                                    }
                                    onSelectionChange(next)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            TcCheckbox(
                                checked = key in (selected ?: emptySet()),
                                onCheckedChange = {
                                    val cur = selected ?: emptySet()
                                    onSelectionChange(if (it) cur + key else cur - key)
                                },
                            )
                        }
                    }
                    columns.forEach { col ->
                        Box(
                            modifier = Modifier
                                .weight(col.weight)
                                .padding(horizontal = TcSpacing.SM, vertical = TcSpacing.XS),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            col.cell(row)
                        }
                    }
                }
            }
        }
    }
}
