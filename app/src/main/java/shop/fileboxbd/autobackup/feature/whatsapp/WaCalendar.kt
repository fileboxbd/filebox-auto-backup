package shop.fileboxbd.autobackup.feature.whatsapp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.Body
import shop.fileboxbd.autobackup.core.ui.FbCard
import shop.fileboxbd.autobackup.core.ui.Muted
import shop.fileboxbd.autobackup.core.ui.Pill
import shop.fileboxbd.autobackup.core.ui.PrimaryButton
import shop.fileboxbd.autobackup.core.ui.QuietButton
import shop.fileboxbd.autobackup.core.ui.Title
import shop.fileboxbd.autobackup.core.ui.Tone
import shop.fileboxbd.autobackup.whatsapp.Manifest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val DAYS = listOf("রবি", "সোম", "মঙ্গল", "বুধ", "বৃহঃ", "শুক্র", "শনি")

private fun dayOf(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

/** Screen 13: the last 30 days. A day without a copy is grey. */
@Composable
fun WaTop(snapshots: List<Manifest>, autoOn: Boolean, busy: Boolean, onRestore: (Manifest) -> Unit, onPapers: () -> Unit, onDelete: (Manifest) -> Unit = {}) {
    val c = LocalFileBoxColors.current
    val today = LocalDate.now()
    val start = today.minusDays(29)
    val byDay = snapshots.groupBy { dayOf(it.takenAt) }.mapValues { (_, v) -> v.maxBy { it.takenAt } }
    var picked by remember(snapshots) { mutableStateOf(byDay.keys.maxOrNull()) }
    var showHow by remember { mutableStateOf(snapshots.isEmpty()) }
    FbCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("WhatsApp ব্যাকআপ কীভাবে চলে", )
            Box(Modifier.weight(1f))
            QuietButton(if (showHow) "লুকান" else "দেখুন", modifier = Modifier) { showHow = !showHow }
        }
        if (showHow) {
            Body("১. WhatsApp নিজে প্রতি রাতে ২টার দিকে ফোনে চ্যাটের একটা কপি বানায়। এখনই বানাতে: WhatsApp > Settings > Chats > Chat backup > Back up।")
            Body("২. এই অ্যাপ সেই কপিটা আপনার Telegram-এ তুলে রাখে, প্রতি রাতে নিজে নিজে। নিচের \"এখনই চ্যাটের কপি নিন\" চাপলে এখনই ওঠে।")
            Body("৩. WhatsApp-এর ছবি, ভিডিও আর ভয়েস ফোনের অন্য ফাইলের সঙ্গেই নিজে নিজে ওঠে।")
            Body("৪. ফেরত আনতে: ক্যালেন্ডারে দিন বেছে \"এই দিনের চ্যাট ফেরত আনুন\" চাপুন, তারপর অ্যাপের ধাপগুলো মানুন। একই নম্বর লাগবে।")
            Muted("আপনার WhatsApp-এ লগইন করা হয় না, মেসেজও পড়া হয় না। শুধু WhatsApp-এর নিজের ব্যাকআপ ফাইলের কপি রাখা হয়।")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("চ্যাটের ৩০ দিনের কপি", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
        Pill(if (autoOn) "অটো চালু" else "অটো বন্ধ", if (autoOn) Tone.SAFE else Tone.NEUTRAL)
    }
    Muted("ফোনে থাকে শুধু শেষ ৭ দিনের কপি")
    FbCard {
        Row(Modifier.fillMaxWidth()) {
            DAYS.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.weight(1f)) }
        }
        // Pad the first week so columns line up with weekdays (Sunday first).
        val lead = start.dayOfWeek.value % 7
        val cells: List<LocalDate?> = List(lead) { null } + (0..29).map { start.plusDays(it.toLong()) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 7) {
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (d != null) {
                            val has = byDay[d] != null
                            val sel = d == picked
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                    .background(if (has) (if (sel) BrandRed else c.folders[2]) else c.background)
                                    .border(if (d == today) 1.5.dp else 0.dp, if (d == today) BrandRed else Color.Transparent, RoundedCornerShape(10.dp))
                                    .clickable(enabled = has) { picked = d }
                                    .semantics { contentDescription = "${d.dayOfMonth}: " + if (has) "কপি আছে" else "কপি নেই" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    BanglaFormat.number(d.dayOfMonth.toLong()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (has && sel) Color.White else if (has) c.folderText else c.textMuted.copy(alpha = 0.6f),
                                )
                            }
                        }
                    }
                }
            }
        }
        val snap = picked?.let { byDay[it] }
        if (snap != null) {
            Body(BanglaFormat.dateTime(snap.waBackupTime.takeIf { it > 0 } ?: snap.takenAt) + ", " + BanglaFormat.size(snap.totalSize))
            PrimaryButton("এই দিনের চ্যাট ফেরত আনুন", enabled = !busy) { onRestore(snap) }
            QuietButton("এই দিনের কপি মুছুন", enabled = !busy) { onDelete(snap) }
        } else {
            Muted("এখনো কোনো কপি নেই। রাতে WhatsApp নিজের কপি বানানোর পর এখানে আসবে।")
        }
    }
    FbCard {
        Title("WhatsApp-এর ব্যাকআপে পাসওয়ার্ড আছে?")
        Muted("থাকলে সেটা ছাড়া চ্যাট আর খুলবে না। এখনই লিখে রাখুন।")
        QuietButton("জরুরি কাগজে রাখুন") { onPapers() }
        Muted("ফাইলটা WhatsApp-এর তালায় থাকে, এখানে মেসেজ পড়া যায় না।")
    }
}
