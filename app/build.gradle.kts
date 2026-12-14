package com.example.autodash

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.facebook.CallbackManager
import com.facebook.FacebookCallback
import com.facebook.FacebookException
import com.facebook.login.LoginManager
import com.facebook.login.LoginResult
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val callbacks = CallbackManager.Factory.create()
    private var pages by mutableStateOf(listOf<JSONObject>())
    private val scope = MainScope()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Core.init(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        LoginManager.getInstance().registerCallback(callbacks, object : FacebookCallback<LoginResult> {
            override fun onSuccess(result: LoginResult) {
                val token = result.accessToken.token
                scope.launch {
                    try {
                        pages = withContext(Dispatchers.IO) { Core.pages(token) }
                        if (pages.isEmpty()) Core.log("No authorized Pages found")
                    } catch (e: Exception) { Core.log("Pages: ${e.message}") }
                    LoginManager.getInstance().logOut() // clears the SDK's own token cache
                }
            }
            override fun onCancel() = Core.log("Login cancelled")
            override fun onError(error: FacebookException) = Core.log("Login: ${error.message}")
        })
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { App() } } }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun service() { startForegroundService(Intent(this, AutoService::class.java)) }

    @Composable private fun App() {
        var tab by remember { mutableStateOf("Dashboard") }
        Scaffold(bottomBar = {
            NavigationBar {
                listOf("Dashboard" to "⚡", "Queue" to "🗓", "Settings" to "⚙").forEach { (name, icon) ->
                    NavigationBarItem(selected = tab == name, onClick = { tab = name }, icon = { Text(icon) }, label = { Text(name) })
                }
            }
        }) { pad ->
            Box(Modifier.padding(pad).padding(16.dp)) {
                when (tab) { "Dashboard" -> Dashboard(); "Queue" -> Queue(); else -> Config() }
            }
        }
    }

    @Composable private fun Dashboard() {
        val state by Core.state.collectAsState()
        val logs by Core.logs.collectAsState()
        val queue by Core.queue.collectAsState()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("AUTO: $state", style = MaterialTheme.typography.headlineMedium)
                        Switch(state != "STOPPED", { on -> Core.setState(if (on) "RUNNING" else "STOPPED"); if (on) service() })
                        Button(enabled = state != "STOPPED", onClick = { Core.setState(if (state == "PAUSED") "RUNNING" else "PAUSED"); service() }) {
                            Text(if (state == "PAUSED") "Resume" else "Pause")
                        }
                        Text(listOf("pending", "published", "failed").joinToString(" · ") { s -> "${queue.count { it.status == s }} $s" })
                    }
                }
            }
            item { Text("Activity", style = MaterialTheme.typography.titleMedium) }
            items(logs) { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }

    @Composable private fun Field(label: String, value: String, secret: Boolean = false, change: (String) -> Unit) {
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) },
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
    }

    @Composable private fun Queue() {
        val queue by Core.queue.collectAsState()
        val format = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false } }
        var target by remember { mutableStateOf("Facebook") }
        var text by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var time by remember { mutableStateOf(format.format(Date(System.currentTimeMillis() + 600000))) }
        var error by remember { mutableStateOf("") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row { listOf("Facebook", "Instagram").forEach { FilterChip(target == it, { target = it }, { Text(it) }, Modifier.padding(end = 8.dp)) } }
                Field("Caption / message", text) { text = it }
                Field("Public HTTPS image URL (required for Instagram)", url) { url = it }
                Field("Time (yyyy-MM-dd HH:mm)", time) { time = it }
                Text(error)
                Button(onClick = {
                    val at = runCatching { format.parse(time)?.time }.getOrNull()
                    error = when {
                        at == null -> "Invalid time"
                        url.isNotEmpty() && !url.startsWith("https://") -> "URL must use https"
                        target == "Instagram" && url.isEmpty() -> "Instagram needs a JPEG image URL"
                        text.isBlank() && url.isEmpty() -> "Add a message or image"
                        else -> { Core.edit { it + Post(System.currentTimeMillis(), target, text, url, at) }; text = ""; url = ""; "Scheduled" }
                    }
                }) { Text("Schedule") }
            }
            items(queue, key = { it.id }) { post ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${post.target} · ${format.format(Date(post.at))} · ${post.status}")
                        Text(post.text)
                        TextButton(onClick = { Core.edit { list -> list.filter { it.id != post.id } } }) { Text("Delete") }
                    }
                }
            }
        }
    }

    @Composable private fun Config() {
        var bot by remember { mutableStateOf(Core.get("botToken")) }
        var chat by remember { mutableStateOf(Core.get("chatId")) }
        var overlay by remember { mutableStateOf(Core.get("overlay") == "on") }
        var account by remember { mutableStateOf(Core.get("pageName")) }
        val login = rememberLauncherForActivityResult(LoginManager.getInstance().createLogInActivityResultContract(callbacks)) {}
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Field("Telegram bot token", bot, true) { bot = it }
                Field("Allowed private chat ID", chat) { chat = it }
                Button(onClick = { Core.put("botToken", bot.trim()); Core.put("chatId", chat.trim()); service(); Core.log("Telegram saved") }) { Text("Save and listen") }
                Row { Switch(overlay, {
                    overlay = it
                    Core.put("overlay", if (it) "on" else "off")
                    if (it && !Settings.canDrawOverlays(this@MainActivity))
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    else service()
                }); Text("  Floating controls") }
                Button(onClick = { service() }) { Text("Apply overlay / restart service") }
                Text("Connected Page: ${account.ifEmpty { "none" }}")
                Button(enabled = getString(R.string.facebook_app_id) != "0", onClick = {
                    login.launch(listOf("pages_show_list", "pages_read_engagement", "pages_manage_posts", "instagram_basic", "instagram_content_publish"))
                }) { Text("Connect with Meta") }
                TextButton(onClick = {
                    listOf("pageToken", "pageId", "pageName", "igId").forEach { Core.put(it, "") }; account = ""
                }) { Text("Disconnect") }
                TextButton(onClick = { Core.setState("STOPPED"); stopService(Intent(this@MainActivity, AutoService::class.java)) }) { Text("Shut down service") }
            }
            items(pages) { page ->
                OutlinedButton(onClick = {
                    Core.put("pageId", page.getString("id")); Core.put("pageToken", page.getString("access_token"))
                    Core.put("igId", page.optJSONObject("instagram_business_account")?.optString("id") ?: "")
                    account = page.getString("name"); Core.put("pageName", account); pages = emptyList()
                }) { Text("Use ${page.getString("name")}") }
            }
        }
    }
}
