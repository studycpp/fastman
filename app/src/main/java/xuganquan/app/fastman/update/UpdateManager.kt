package xuganquan.app.fastman.update

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import xuganquan.app.fastman.data.remote.HttpClient
import java.io.File

data class UpdateInfo(
    val versionCode: Int,
    val message: String,
    val apkUrl: String,
    val apkFileName: String,
)

/**
 * 同时向 Gitee 与 GitHub 请求更新信息，采用最先解析成功的一份；
 * 使用系统 DownloadManager 下载 APK，再通过 FileProvider 调起系统安装程序。
 */
class UpdateManager(
    private val context: Context,
    private val http: HttpClient,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val checkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _completed = MutableSharedFlow<Pair<Long, Boolean>>(extraBufferCapacity = 4)
    val completed: SharedFlow<Pair<Long, Boolean>> = _completed.asSharedFlow()

    private val downloadManager: DownloadManager
        get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(receiverContext: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id <= 0L) return
            val success = runCatching {
                downloadManager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
                    cursor.moveToFirst() &&
                        cursor.getInt(
                            cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS),
                        ) == DownloadManager.STATUS_SUCCESSFUL
                } ?: false
            }.getOrDefault(false)
            _completed.tryEmit(id to success)
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    /** 两个地址并发请求，返回最先解析成功的结果。 */
    suspend fun check(): Result<UpdateInfo> {
        val channel = Channel<Result<UpdateInfo>>(Channel.CONFLATED)
        UPDATE_URLS.forEach { url ->
            checkScope.launch { channel.send(runCatching { fetch(url) }) }
        }
        var lastError: Throwable? = null
        repeat(UPDATE_URLS.size) {
            val result = channel.receive()
            if (result.isSuccess) return result
            lastError = result.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("更新检查失败"))
    }

    private suspend fun fetch(url: String): UpdateInfo {
        val text = http.getText(
            url = url,
            accept = "application/json",
            timeoutSeconds = 20,
        )
        val json = JSONObject(text)
        val fromGitee = url.contains("gitee.com")
        val suffix = if (fromGitee) "" else "2"
        val info = UpdateInfo(
            versionCode = json.optInt("version_code", 0),
            message = json.optString("version_info$suffix").trim(),
            apkUrl = json.optString("download_url$suffix").trim(),
            apkFileName = json.optString("version_filename").trim(),
        )
        require(info.versionCode > 0) { "更新文件缺少 version_code" }
        require(info.apkUrl.startsWith("http")) { "更新文件缺少下载地址" }
        return info.copy(
            message = info.message.ifBlank { "v${info.versionCode}" },
            apkFileName = info.apkFileName.ifBlank { "fastman.apk" },
        )
    }

    fun download(info: UpdateInfo): Long {
        val request = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("Fastman ${info.message}")
            .setDescription("正在下载更新")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                info.apkFileName,
            )
        return downloadManager.enqueue(request)
    }

    fun install(fileName: String): Result<Unit> = runCatching {
        val file = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            fileName,
        )
        require(file.exists()) { "更新包不存在，请重新下载" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            throw IllegalStateException("请允许安装未知来源应用，然后再次点击安装")
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        val UPDATE_URLS = listOf(
            "https://gitee.com/studycpp/fastman/raw/master/fastman_update.json",
            "https://github.com/studycpp/fastman/raw/main/fastman_update.json",
        )
    }
}
