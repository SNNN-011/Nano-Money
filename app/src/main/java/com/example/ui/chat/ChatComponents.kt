package com.example.ui.chat

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FinancialRecord
import com.example.ui.theme.*
import com.example.ui.config.FormatUtils
import com.example.ui.util.CategoryIconMapper

@Composable
fun UserMessageBubble(text: String) {
    // Palet editorial: pesan pengguna jadi bidang tinta penuh (teks krem),
    // jawaban AI tetap kartu inti terang. Pembedanya jadi kontras warna isi,
    // bukan lagi gelembung kaca bergradien.
    val bubbleShape = RoundedCornerShape(23.dp, 23.dp, 6.dp, 23.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bubble_user"),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(Mango)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            ) {
                Text(
                    text = text,
                    color = Cocoa,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
fun UserImageMessageBubble(bitmap: Bitmap) {
    val bubbleShape = RoundedCornerShape(CornerRadius.bezelCore)

    // Ukuran gambar ditetapkan eksplisit, dibatasi 250dp x 330dp dengan rasio
    // aslinya tetap. Sebelumnya lebar penuh gelembung (85% layar) sehingga foto
    // hampir menutupi seluruh layar.
    //
    // Image di Compose itu Spacer + drawBehind, dan Spacer hanya mengambil
    // maxWidth/maxHeight kalau sisi itu berukuran fixed. Jadi tidak bisa
    // mengandalkan fillMaxWidth (tingginya 0) atau aspectRatio + heightIn
    // (heightIn menurunkan plafon, bukan menaikkan tinggi). `size` dengan dua
    // nilai pasti adalah satu-satunya cara yang aman.
    val maxWidth = 250.dp
    val maxHeight = 330.dp
    val ratio = if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height.toFloat() else 1f
    val imageWidth = minOf(maxWidth, maxHeight * ratio)
    val imageHeight = imageWidth / ratio

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bubble_user_image"),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(Ink)
                    .padding(6.dp)
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Struk belanja",
                    modifier = Modifier
                        .size(width = imageWidth, height = imageHeight)
                        .clip(RoundedCornerShape(CornerRadius.md)),
                    contentScale = ContentScale.Fit,
                    // Medium memakai mipmap, jadi gambar yang diperkecil tetap
                    // tajam (bawaan Low = bilinear biasa, terlihat kabur).
                    filterQuality = FilterQuality.Medium
                )
            }
        }
    }
}

@Composable
fun AiMessageBubble(
    text: String,
    record: FinancialRecord?,
    isError: Boolean = false,
    onRetry: (() -> Unit)? = null
) {
    val bubbleShape = RoundedCornerShape(CornerRadius.bezelCore)

    // Kegagalan diberi batas aksen supaya beda jelas dari jawaban AI biasa.
    val bubbleBorder = if (isError) {
        Modifier.border(1.dp, BurntOrange.copy(alpha = 0.45f), bubbleShape)
    } else {
        Modifier.border(1.dp, Hairline, bubbleShape)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bubble_ai"),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.fillMaxWidth(0.9f)
        ) {
            Box(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(if (isError) BurntOrange.copy(alpha = 0.08f) else InputFill)
                    .then(bubbleBorder)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    if (isError) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = BurntOrange,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(Spacing.sm))
                    }
                    Text(
                        text = text,
                        color = Ink,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Tombol ulangi hanya untuk kegagalan yang teksnya masih bisa dikirim ulang.
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("retry_ai_button"),
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xs),
                    colors = ButtonDefaults.textButtonColors(contentColor = BurntOrange)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.xs))
                    Text(
                        text = "Coba lagi di HP",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // Confirmation transaction card
            if (record != null) {
                Spacer(modifier = Modifier.height(Spacing.sm))
                ConfirmationTransactionCard(record = record)
            }
        }
    }
}

@Composable
fun ConfirmationTransactionCard(record: FinancialRecord) {
    Card(
        modifier = Modifier
            .fillMaxWidth(0.95f)
            .testTag("confirmation_card"),
        shape = RoundedCornerShape(CornerRadius.md),
        colors = CardDefaults.cardColors(containerColor = CardCore),
        border = BorderStroke(1.dp, Hairline)
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            // Header Pill: Room Saved Indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ForestGreen.copy(alpha = 0.12f))
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = ForestGreen,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Tersimpan",
                    color = ForestGreen,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
            }

            // Description and Amount
            Column {
                Text(
                    text = record.description,
                    color = Ink,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = Modifier.height(2.dp))
                val isIncome = record.type == "income"
                Text(
                    text = "${if (isIncome) "+" else "-"} ${FormatUtils.formatRupiah(record.amount)}",
                    color = if (isIncome) ForestGreen else BurntOrange,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                )
            }

            HorizontalDivider(color = Hairline)

            // Metadata Detail Grid (Kategori, Tanggal, Notes)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Category: emoji dari nama kategori dibuang, selalu ikon garis
                // yang sama dengan daftar transaksi di tab lain.
                val (_, cleanCategory) = CategoryIconMapper.extractEmojiAndLabel(record.category)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = CategoryIconMapper.getIcon(record.category),
                        contentDescription = "Kategori",
                        tint = InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = cleanCategory,
                        color = InkMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                // Date
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = "Tanggal",
                        tint = InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = FormatUtils.formatDate(record.date),
                        color = InkMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
fun TypingIndicatorRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Status ini tidak terlihat mata, jadi harus dibacakan ke TalkBack.
            .semantics { stateDescription = "Asisten AI sedang menyiapkan jawaban" }
            .testTag("typing_indicator"),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(CornerRadius.bezelCore))
                    .background(CardCore)
                    .border(1.dp, Hairline, RoundedCornerShape(CornerRadius.bezelCore))
            ) {
                TypingIndicatorBubble()
            }
        }
    }
}

@Composable
fun TypingIndicatorBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val dot1Alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 600
                0.2f at 0
                1.0f at 200
                0.2f at 400
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot1"
    )
    val dot2Alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 600
                0.2f at 150
                1.0f at 350
                0.2f at 550
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot2"
    )
    val dot3Alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 600
                0.2f at 300
                1.0f at 500
                0.2f at 600
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "dot3"
    )

    Row(
        modifier = Modifier
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Ink.copy(alpha = dot1Alpha)))
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Ink.copy(alpha = dot2Alpha)))
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Ink.copy(alpha = dot3Alpha)))
    }
}

@Composable
internal fun ReceiptStatusCard(
    title: String,
    detail: String,
    success: Boolean,
    receiptTitle: String? = null,
    receiptTotal: Long? = null,
    onChoosePhoto: (() -> Unit)? = null
) {
    val accent = if (success) ForestGreen else BurntOrange
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CornerRadius.md),
        colors = CardDefaults.cardColors(containerColor = CreamRaised),
        border = BorderStroke(1.dp, Hairline)
    ) {
        Column(
            Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Icon(
                    if (success) Icons.Default.Check else Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
            }
            if (receiptTitle != null) Text(receiptTitle, style = MaterialTheme.typography.bodyMedium, color = Ink)
            if (receiptTotal != null) {
                Text(
                    FormatUtils.formatRupiah(receiptTotal),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Ink
                )
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            if (onChoosePhoto != null) {
                OutlinedButton(
                    onClick = onChoosePhoto,
                    modifier = Modifier.heightIn(min = 48.dp).align(Alignment.End),
                    shape = RoundedCornerShape(CornerRadius.sm),
                    border = BorderStroke(1.dp, Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)
                ) {
                    Text("Ganti foto")
                }
            }
        }
    }
}

@Composable
fun ScanningReceiptIndicatorRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.md)
            .semantics { stateDescription = "Sedang membaca struk belanja dengan AI" }
            .testTag("scanning_receipt_indicator"),
        contentAlignment = Alignment.CenterStart
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(CornerRadius.bezelCore)),
            colors = CardDefaults.cardColors(containerColor = CardCore),
            border = BorderStroke(1.dp, Hairline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Ikon struk tenang: tanpa laser, ring berputar, atau pulsing.
                // Status proses dibawa oleh teks dan progress bawaan aplikasi.
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CreamRaised)
                        .border(1.dp, Hairline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = "Membaca struk",
                        tint = BurntOrange,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(Spacing.md))

                // Reassuring copy and mini progress bar
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Membaca struk",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Ink
                        )
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "AI sedang membaca nominal, tanggal, dan rincian transaksi.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = InkMuted
                        )
                    )
                }
            }
        }
    }
}
