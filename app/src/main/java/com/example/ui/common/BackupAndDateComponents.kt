package com.example.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.ui.components.EditorialDialog
import com.example.ui.components.EditorialDialogCard
import com.example.ui.components.HairlineDivider
import com.example.ui.theme.*
import java.time.YearMonth
import java.util.*

@Composable
fun CustomDatePickerDialog(
    initialTimeMs: Long,
    onDateSelected: (Long) -> Unit,
    onDismissRequest: () -> Unit
) {
    val calendar = remember { Calendar.getInstance().apply { timeInMillis = initialTimeMs } }
    var selectedDay by remember { mutableIntStateOf(calendar.get(Calendar.DAY_OF_MONTH)) }
    var selectedMonth by remember { mutableIntStateOf(calendar.get(Calendar.MONTH)) }
    var selectedYear by remember { mutableIntStateOf(calendar.get(Calendar.YEAR)) }

    val months = remember {
        listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
    }

    // Hari tidak boleh melampaui panjang bulan yang dipilih (31 Januari
    // pindah ke Februari harus langsung jadi 28/29, bukan menunggu konfirmasi).
    LaunchedEffect(selectedMonth, selectedYear) {
        val maxDay = Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
        if (selectedDay > maxDay) selectedDay = maxDay
    }

    EditorialDialog(onDismissRequest = onDismissRequest) {
        EditorialDialogCard(title = "Atur tanggal") {
                Text(
                    text = String.format(
                        Locale.forLanguageTag("id-ID"),
                        "%02d %s %d",
                        selectedDay,
                        months[selectedMonth],
                        selectedYear
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = SerifFamily,
                    color = Ink
                )

                HairlineDivider()

                // Tiga pemilih sebaris dengan kotak nilai, sama seperti
                // dialog Atur tanggal di desain: label mono, angka serif di
                // dalam kotak, panah tinta redup.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    NumberPickerColumn(
                        label = "Hari",
                        value = selectedDay,
                        range = 1..31,
                        onValueChange = { selectedDay = it },
                        valueFormatter = { "%02d".format(it) },
                        boxed = true
                    )

                    PickerColumn(
                        label = "Bulan",
                        valueText = months[selectedMonth].substring(0, 3),
                        onUp = { selectedMonth = if (selectedMonth < 11) selectedMonth + 1 else 0 },
                        onDown = { selectedMonth = if (selectedMonth > 0) selectedMonth - 1 else 11 },
                        boxed = true
                    )

                    NumberPickerColumn(
                        label = "Tahun",
                        value = selectedYear,
                        range = 2020..2035,
                        onValueChange = { selectedYear = it },
                        boxed = true
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    EditorialButton(
                        text = "Batal",
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                        style = EditorialButtonStyle.Ghost,
                        trailingArrow = false,
                        accent = InkMuted
                    )
                    EditorialButton(
                        text = "Pilih tanggal",
                        onClick = {
                            val outCal = Calendar.getInstance().apply {
                                set(Calendar.YEAR, selectedYear)
                                set(Calendar.MONTH, selectedMonth)
                                val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
                                set(Calendar.DAY_OF_MONTH, selectedDay.coerceAtMost(maxDay))
                                set(Calendar.HOUR_OF_DAY, 12)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            onDateSelected(outCal.timeInMillis)
                        },
                        modifier = Modifier.weight(1f),
                        trailingArrow = false
                    )
                }
        }
    }
}

/** Varian Bulan–Tahun dari dialog tanggal bersama, untuk anggaran bulanan di Dashboard dan pilihan bulan langsung di Kalender. */
@Composable
fun PilihBulanDialog(
    initial: YearMonth,
    onSelected: (YearMonth) -> Unit,
    onDismissRequest: () -> Unit
) {
    var selectedMonth by remember { mutableIntStateOf(initial.monthValue - 1) }
    var selectedYear by remember { mutableIntStateOf(initial.year) }
    val months = remember {
        listOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")
    }

    EditorialDialog(onDismissRequest = onDismissRequest) {
        EditorialDialogCard(title = "Pilih bulan") {
            Text(
                text = "${months[selectedMonth]} $selectedYear",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = SerifFamily,
                color = Ink
            )
            HairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PickerColumn(
                    label = "Bulan",
                    valueText = months[selectedMonth].substring(0, 3),
                    onUp = { selectedMonth = if (selectedMonth < 11) selectedMonth + 1 else 0 },
                    onDown = { selectedMonth = if (selectedMonth > 0) selectedMonth - 1 else 11 },
                    boxed = true
                )
                NumberPickerColumn(
                    label = "Tahun",
                    value = selectedYear,
                    range = 2020..2035,
                    onValueChange = { selectedYear = it },
                    boxed = true
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                EditorialButton(
                    text = "Batal",
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                    style = EditorialButtonStyle.Ghost,
                    trailingArrow = false,
                    accent = InkMuted
                )
                EditorialButton(
                    text = "Pilih bulan",
                    onClick = { onSelected(YearMonth.of(selectedYear, selectedMonth + 1)) },
                    modifier = Modifier.weight(1f),
                    trailingArrow = false
                )
            }
        }
    }
}

/** Varian satu hari dalam bulan untuk transaksi berulang: ringkasan jadwal, satu kontrol Hari. */
@Composable
fun TanggalRutinitasDialog(
    initialDay: Int,
    onSelected: (Int) -> Unit,
    onDismissRequest: () -> Unit
) {
    var selectedDay by remember { mutableIntStateOf(initialDay.coerceIn(1, 31)) }

    EditorialDialog(onDismissRequest = onDismissRequest) {
        EditorialDialogCard(title = "Tanggal rutinitas") {
            Text(
                text = "Tanggal $selectedDay setiap bulan",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = SerifFamily,
                color = Ink
            )
            HairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                NumberPickerColumn(
                    label = "Hari",
                    value = selectedDay,
                    range = 1..31,
                    onValueChange = { selectedDay = it },
                    valueFormatter = { "%02d".format(it) },
                    boxed = true
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                EditorialButton(
                    text = "Batal",
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                    style = EditorialButtonStyle.Ghost,
                    trailingArrow = false,
                    accent = InkMuted
                )
                EditorialButton(
                    text = "Pilih tanggal",
                    onClick = { onSelected(selectedDay) },
                    modifier = Modifier.weight(1f),
                    trailingArrow = false
                )
            }
        }
    }
}

@Composable
fun NumberPickerColumn(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    valueFormatter: (Int) -> String = { it.toString() },
    boxed: Boolean = false
) {
    PickerColumn(
        label = label,
        valueText = valueFormatter(value),
        onUp = { if (value < range.last) onValueChange(value + 1) },
        onDown = { if (value > range.first) onValueChange(value - 1) },
        boxed = boxed
    )
}

/** Satu kolom pemilih: label mono, angka serif (opsional dalam kotak nilai), dua panah redup. */
@Composable
internal fun PickerColumn(
    label: String,
    valueText: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    boxed: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        com.example.ui.components.Eyebrow(text = label)
        IconButton(onClick = onUp, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = "Naikkan $label",
                tint = InkMuted,
                modifier = Modifier.size(20.dp)
            )
        }
        if (boxed) {
            val shape = RoundedCornerShape(CornerRadius.md)
            val boxColor = if (LocalEditorial.isDark) CardCore else Cream
            Box(
                modifier = Modifier
                    .width(80.dp)
                    .clip(shape)
                    .background(boxColor)
                    .border(1.dp, HairlineStrong, shape)
                    .padding(vertical = Spacing.sm),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = SerifFamily,
                    color = Ink
                )
            }
        } else {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = SerifFamily,
                color = Ink,
                modifier = Modifier.padding(vertical = Spacing.xs)
            )
        }
        IconButton(onClick = onDown, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Turunkan $label",
                tint = InkMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
