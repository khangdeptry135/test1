package com.example.checkamthanh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException

class OkHttpDownloaderImpl : Downloader() {
    private val client = OkHttpClient()
    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: NpRequest): NpResponse {
        val builder = Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
        request.headers().forEach { (k, vals) -> vals.forEach { v -> builder.addHeader(k, v) } }
        val resp = client.newCall(builder.build()).execute()
        val bodyStr = resp.body?.string() ?: ""
        if (resp.code == 429) throw ReCaptchaException("Rate limited (429)", request.url())
        return NpResponse(resp.code, resp.message, resp.headers.toMultimap(), bodyStr, resp.request.url.toString())
    }
}

data class VideoAudioRow(val title: String, val tracks: List<String>)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NewPipe.init(OkHttpDownloaderImpl())
        setContent { MaterialTheme { ChannelScannerScreen() } }
    }
}

@Composable
fun ChannelScannerScreen() {
    var urlInput by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Dan link kenh YouTube roi bam Quet") }
    var running by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<VideoAudioRow>>(emptyList()) }
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = urlInput, onValueChange = { urlInput = it },
            label = { Text("Link kenh YouTube") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val target = urlInput.trim()
                if (target.isEmpty() || running) return@Button
                running = true; rows = emptyList()
                scope.launch {
                    val result = scanChannel(target) { cur, tot, title -> status = "Dang quet $cur/$tot: $title" }
                    rows = result; status = "Xong: ${result.size} video"; running = false
                }
            },
            enabled = !running, modifier = Modifier.fillMaxWidth()
        ) { Text(if (running) "Dang quet..." else "Quet video & ban am thanh") }
        Spacer(Modifier.height(8.dp))
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        Text("Ban am thanh: ${item.tracks.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private suspend fun scanChannel(channelUrl: String, onProgress: (Int, Int, String) -> Unit): List<VideoAudioRow> =
    withContext(Dispatchers.IO) {
        val ch = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl)
        val videos = ch.relatedItems.filterIsInstance<StreamInfoItem>()
        val output = mutableListOf<VideoAudioRow>()
        videos.forEachIndexed { idx, vid ->
            val vidTitle = vid.name ?: "Video"
            onProgress(idx + 1, videos.size, vidTitle)
            try {
                val info = StreamInfo.getInfo(ServiceList.YouTube, vid.url)
                val tracks = info.audioStreams.mapNotNull { stream ->
                    val lang = stream.audioLocale?.toLanguageTag() ?: stream.audioTrackName ?: "default"
                    val kind = when {
                        stream.audioTrackType?.name?.contains("DUB", true) == true -> "dub"
                        stream.audioTrackType?.name?.contains("ORIGINAL", true) == true -> "orig"
                        else -> null
                    }
                    if (kind != null) "$lang [$kind]" else lang
                }.distinct().sorted()
                output.add(VideoAudioRow(info.name ?: vidTitle, if (tracks.isEmpty()) listOf("1 ban mac dinh") else tracks))
            } catch (e: Exception) {
                output.add(VideoAudioRow(vidTitle, listOf("Loi: ${e.message ?: "khong doc duoc"}")))
            }
        }
        output
    }
