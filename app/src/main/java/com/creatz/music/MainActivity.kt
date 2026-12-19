package com.creatz.music

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private val bg = Color(0xFF101013)
private val card = Color(0xFF1D1D23)
private val muted = Color(0xFF9B9BA5)
private val accent = Color(0xFFCE82A0)
data class Song(val name: String, val audio: String = "")
data class Project(val name: String, val genre: String, val concept: String, val songs: List<Song> = emptyList())

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { CREATZ() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CREATZ() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("creatz", 0) }
    fun readProjects(): List<Project> = runCatching {
        val arr = JSONArray(prefs.getString("projects", "[]"))
        (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i); val s = p.optJSONArray("songs") ?: JSONArray()
            Project(p.optString("name"), p.optString("genre"), p.optString("concept"),
                (0 until s.length()).map { j -> val x=s.getJSONObject(j); Song(x.optString("name"), x.optString("audio")) })
        }
    }.getOrDefault(emptyList())
    var projects by remember { mutableStateOf(readProjects()) }
    var page by remember { mutableIntStateOf(0) }
    var opened by remember { mutableIntStateOf(-1) }
    var showDialog by remember { mutableStateOf(false) }
    var albumName by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Alternative R&B") }
    var concept by remember { mutableStateOf("") }
    var songName by remember { mutableStateOf("") }
    fun save() {
        val arr=JSONArray()
        projects.forEach { p ->
            val songs=JSONArray(); p.songs.forEach { songs.put(JSONObject().put("name",it.name).put("audio",it.audio)) }
            arr.put(JSONObject().put("name",p.name).put("genre",p.genre).put("concept",p.concept).put("songs",songs))
        }
        prefs.edit().putString("projects",arr.toString()).apply()
    }
    val audioPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if(uri!=null && opened in projects.indices && projects[opened].songs.isNotEmpty()) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val p=projects[opened]
            projects=projects.toMutableList().also { it[opened]=p.copy(songs=p.songs.dropLast(1)+p.songs.last().copy(audio=uri.toString())) }; save()
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(background=bg,surface=card,primary=accent,onBackground=Color.White,onSurface=Color.White,secondary=muted)) {
        Scaffold(containerColor=bg, bottomBar={
            NavigationBar(containerColor=card) {
                listOf("Home","Albums","Demos","Library").forEachIndexed { i,label ->
                    val icon=when(i){0->Icons.Default.Home;1->Icons.Default.Album;2->Icons.Default.GraphicEq;else->Icons.Default.LibraryMusic}
                    NavigationBarItem(selected=page==i,onClick={page=i;opened=-1},icon={Icon(icon,label)},label={Text(label)},
                        colors=NavigationBarItemDefaults.colors(selectedIconColor=accent,selectedTextColor=accent,indicatorColor=Color(0xFF3A2933),unselectedIconColor=muted,unselectedTextColor=muted))
                }
            }
        }, floatingActionButton={ if(page==0||page==1) FloatingActionButton(onClick={showDialog=true},containerColor=accent){Icon(Icons.Default.Add,"New album")} }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=22.dp)) {
                Row(Modifier.fillMaxWidth().padding(top=20.dp,bottom=28.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Column { Text("CREATZ",color=accent,fontWeight=FontWeight.Bold); Text("MUSIC IDEA STUDIO",color=muted,style=MaterialTheme.typography.labelSmall) }
                    Icon(Icons.Default.Search,"Search",tint=muted)
                }
                when(page) {
                    0 -> {
                        Text("Your creative space",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("Keep every idea moving.",color=muted,modifier=Modifier.padding(top=6.dp,bottom=26.dp))
                        Heading("Recently worked on")
                        if(projects.isEmpty()) Placeholder("Your first album starts here","Create an album to collect concepts, tracks and demos.")
                        projects.take(4).forEachIndexed { i,p -> ProjectRow(p,i){opened=i;page=1} }
                        Spacer(Modifier.height(18.dp)); Heading("Quick capture")
                        Placeholder("Catch an idea","Start a project and add your first track.")
                    }
                    1 -> if(opened in projects.indices) {
                        val p=projects[opened]
                        TextButton(onClick={opened=-1}){Text("‹  All albums")}
                        Text(p.name,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("${p.genre}  •  ${p.songs.size} tracks",color=muted,modifier=Modifier.padding(top=6.dp,bottom=12.dp))
                        if(p.concept.isNotBlank()) Text(p.concept,color=muted,modifier=Modifier.padding(bottom=18.dp))
                        Heading("Tracklist")
                        p.songs.forEachIndexed { i,s -> ListItem(headlineContent={Text("${i+1}.  ${s.name}")},supportingContent={Text(if(s.audio.isBlank())"No demo attached" else "Audio attached",color=muted)},colors=ListItemDefaults.colors(containerColor=Color.Transparent)) }
                        OutlinedTextField(songName,{songName=it},modifier=Modifier.fillMaxWidth(),label={Text("New track title")},singleLine=true)
                        Button(onClick={if(songName.isNotBlank()){projects=projects.toMutableList().also{it[opened]=p.copy(songs=p.songs+Song(songName.trim()))};songName="";save()}},modifier=Modifier.padding(top=12.dp)){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Add track")}
                        if(p.songs.isNotEmpty()) TextButton(onClick={audioPicker.launch(arrayOf("audio/*"))}){Icon(Icons.Default.AudioFile,null);Text("Attach audio to latest track")}
                    } else {
                        Text("Albums",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("Your projects, one place.",color=muted,modifier=Modifier.padding(top=6.dp,bottom=24.dp))
                        if(projects.isEmpty()) Placeholder("No albums yet","Tap + to create your first album.")
                        projects.forEachIndexed { i,p -> ProjectRow(p,i){opened=i} }
                    }
                    2 -> {
                        Text("Demo library",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("Audio ideas attached to your tracks.",color=muted,modifier=Modifier.padding(top=6.dp,bottom=24.dp))
                        val demos=projects.flatMap{p->p.songs.filter{it.audio.isNotBlank()}.map{p.name to it}}
                        if(demos.isEmpty()) Placeholder("No demos yet","Open an album, add a track, then attach an audio file.")
                        demos.forEach{(album,song)->ListItem(leadingContent={Icon(Icons.Default.AudioFile,null,tint=accent)},headlineContent={Text(song.name)},supportingContent={Text(album,color=muted)},colors=ListItemDefaults.colors(containerColor=Color.Transparent))}
                    }
                    else -> {
                        Text("Your library",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                        Text("A home for the details behind the music.",color=muted,modifier=Modifier.padding(top=6.dp,bottom=24.dp))
                        Heading("Creative tools")
                        Placeholder("Lyrics & notes","Keep writing, stories and production notes together.")
                        Placeholder("Moodboard","Collect the visual direction for your next project.")
                        Placeholder("Archive","Completed ideas can live here.")
                    }
                }
            }
        }
        if(showDialog) AlertDialog(onDismissRequest={showDialog=false},title={Text("New album")},text={
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                OutlinedTextField(albumName,{albumName=it},label={Text("Album title")},singleLine=true)
                OutlinedTextField(genre,{genre=it},label={Text("Genre")},singleLine=true)
                OutlinedTextField(concept,{concept=it},label={Text("Album concept")},minLines=2)
            }
        },confirmButton={TextButton(onClick={if(albumName.isNotBlank()){projects=projects+Project(albumName.trim(),genre.trim(),concept.trim());save();albumName="";concept="";showDialog=false;page=1;opened=projects.lastIndex}}){Text("Create")}},dismissButton={TextButton(onClick={showDialog=false}){Text("Cancel")}})
    }
}

@Composable private fun Heading(text:String){Text(text,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=14.dp))}
@Composable private fun Placeholder(title:String,body:String){Column(Modifier.fillMaxWidth().padding(bottom=14.dp).background(card,RoundedCornerShape(18.dp)).padding(18.dp)){Text(title,fontWeight=FontWeight.SemiBold);Text(body,color=muted,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(top=6.dp))}}
@Composable private fun ProjectRow(p:Project,index:Int,onClick:()->Unit){
    Row(Modifier.fillMaxWidth().padding(bottom=14.dp).background(card,RoundedCornerShape(18.dp)).clickable{onClick()}.padding(14.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(62.dp).background(listOf(Color(0xFF55384D),Color(0xFF34445B),Color(0xFF51443A),Color(0xFF3D4055))[index%4],RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Icon(Icons.Default.Album,null,tint=Color.White,modifier=Modifier.size(28.dp))}
        Column(Modifier.weight(1f).padding(start=14.dp)){Text(p.name,fontWeight=FontWeight.SemiBold);Text("${p.genre}  •  ${p.songs.size} tracks",color=muted,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=5.dp))}
    }
}
