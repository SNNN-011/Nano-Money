package com.example.ui.export

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
internal fun AccountOverview(name:String?, email:String?, signedIn:Boolean, backup:String, sync:String,
    deleted:Int, empty:Boolean?, settings:()->Unit, profile:()->Unit, page:(SimpanPage)->Unit,
    importCsv:()->Unit, sample:()->Unit, clear:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text("Akun",Modifier.weight(1f),style=MaterialTheme.typography.headlineLarge,color=Ink)
        RoundAction(Icons.Outlined.Settings,"Pengaturan",action=settings)
    }
    Row(Modifier.fillMaxWidth().clickable(onClick=profile).padding(vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(54.dp).background(Mango,CircleShape),contentAlignment=Alignment.Center) {
            val initial=(name?.takeIf { it.isNotBlank() } ?: email)?.take(1)?.uppercase()
            if (initial.isNullOrBlank()) Icon(Icons.Outlined.Person,null,tint=Cocoa)
            else Text(initial,style=MaterialTheme.typography.headlineSmall,color=Cocoa)
        }
        Column(Modifier.weight(1f)) {
            Text(if(signedIn)name?.takeIf {it.isNotBlank()} ?: "Akun Google" else "Masuk dengan Google",
                style=MaterialTheme.typography.titleLarge,color=Ink)
            Text(if(signedIn)email.orEmpty() else "Untuk sinkronisasi dan cadangan Drive",
                style=MaterialTheme.typography.bodySmall,color=InkMuted)
        }
        Icon(Icons.Outlined.ChevronRight,null,tint=InkMuted)
    }
    Surface(onClick={page(SimpanPage.DRIVE)}, modifier=Modifier.fillMaxWidth().testTag("account_backup_card"),
        color=Mango,shape=RoundedCornerShape(26.dp)) {
        Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text("Cadangan",style=MaterialTheme.typography.headlineSmall,color=Cocoa)
                Text(backup,style=MaterialTheme.typography.bodySmall,color=Cocoa)
                Spacer(Modifier.height(6.dp))
                Text("Kelola cadangan",Modifier.background(Cocoa,CircleShape).padding(horizontal=14.dp,vertical=12.dp),
                    style=MaterialTheme.typography.labelMedium,color=Color(0xfffff4df))
            }
            BackupCloud()
        }
    }
    Text("Data dan cadangan",Modifier.padding(top=12.dp,bottom=4.dp),style=MaterialTheme.typography.titleLarge,color=Ink)
    @Composable fun RowScope.tile(title:String, detail:String, icon:ImageVector, tint:Color, tag:String, click:()->Unit) {
        Surface(onClick=click,modifier=Modifier.weight(1f).fillMaxHeight().testTag(tag),color=CreamRaised,shape=RoundedCornerShape(20.dp)){
            Column(Modifier.padding(13.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(icon,null,Modifier.size(38.dp).background(tint,RoundedCornerShape(13.dp)).padding(8.dp),tint=Cocoa)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp),tint=InkMuted)
                }
                Spacer(Modifier.height(12.dp))
                Text(title,style=MaterialTheme.typography.labelLarge,color=Ink)
                Text(detail,style=MaterialTheme.typography.bodySmall,color=InkMuted)
            }
        }
    }
    Row(Modifier.height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        tile("Sinkronisasi",sync,Icons.Outlined.Sync,Color(0xffd5ebdf),"cloud_detail_row"){page(SimpanPage.CLOUD)}
        tile("Cadangan",backup,Icons.Outlined.CloudUpload,Color(0xffffdda4),"drive_section_toggle"){page(SimpanPage.DRIVE)}
    }
    Row(Modifier.height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        tile("Sampah",if(deleted==0)"Sampah kosong" else "$deleted transaksi",Icons.Outlined.DeleteOutline,Color(0xfff9dada),"trash_detail_row"){page(SimpanPage.TRASH)}
        tile("Impor CSV","Pilih file dari HP",Icons.Outlined.FileUpload,Color(0xffdcdcf9),"account_import_csv",importCsv)
    }
    ActionRow("Tambahkan data contoh",if(empty==false)"Tersedia untuk buku kosong" else null,Icons.Outlined.Add,
        Modifier.background(CreamRaised,RoundedCornerShape(18.dp)).testTag("sample_data_row"),sample)
    ActionRow("Pindahkan semua ke Sampah",null,Icons.Outlined.DeleteOutline,
        Modifier.background(DangerFill,RoundedCornerShape(18.dp)),categoryArt=false,destructive=true,onClick=clear)
}

@Composable
private fun BackupCloud() {
    val cloud = remember { PathParser().parsePathString("M40 79a19 19 0 0 1 0-38a27 27 0 0 1 52 3a18 18 0 0 1 0 35Z").toPath() }
    val arrow = remember { PathParser().parsePathString("M66 67V43m-10 10 10-10 10 10M14 23h12m-6-6v12m81 5h10m-5-5v10").toPath() }
    Canvas(Modifier.width(106.dp).aspectRatio(1.2f)) {
        scale(size.width / 120f, size.height / 100f, Offset.Zero) {
            drawCircle(Color.White.copy(.35f),42f,Offset(69f,53f))
            drawPath(cloud,Color(0xfffff8e9))
            drawPath(cloud,Cocoa,style=Stroke(3f))
            drawPath(arrow,Cocoa,style=Stroke(4f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}
