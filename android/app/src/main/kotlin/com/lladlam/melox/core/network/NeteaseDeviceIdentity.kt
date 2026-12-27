package com.lladlam.melox.core.network

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

/**
 * 全 App 唯一、持久、自洽的网易云「设备档案」。
 *
 * 背景（2026-11-30）：修复前 5 个网络客户端各自 `randomHex(26)` 生成 deviceId，
 * 且**每次进程启动全部重随机** ⇒ 同一账号在一次运行里同时对网易云表现为多台不同
 * iPhone，下次启动再全部换新。开源实现的通行做法是「一次生成、52 位大写 hex、
 * 长期复用」（MyGo / ncm-cloud-sync / PC 端抓包一致）；kumone #221 实测证明
 * eapi 的 UA 与 header 必须同源，混搭（iOS UA 配 PC 字段）即使不带 Cookie 也会 -460。
 *
 * 这里把「设备身份」从各传输类里抽出来做成进程级单例：
 * - [deviceId] 首启生成一次，落 EncryptedSharedPreferences；
 * - [nmtid] / [ntesNuid] / [ntesNnid] / [wnmcId] 同样持久化（修复前是每请求或每启动随机）；
 * - [OS] / [OS_VERSION] / [APP_VERSION] / [BUILD_VERSION] … 一组固定常量，与 [USER_AGENT]
 *   一一对应，避免再出现「iOS 字段配桌面 UA」这种混搭。
 *
 * ⚠ 刻意不做：不伪造 `X-Real-IP`。手机本身就在真实网络出口，伪造只会新增异常；
 *   那是给部署在海外的 API 服务器用的。
 */
object NeteaseDeviceIdentity {
    private const val PREFERENCES_NAME = "melox_netease_device_identity"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_NMTID = "nmtid"
    private const val KEY_NTES_NUID = "ntes_nuid"
    private const val KEY_NTES_NNID = "ntes_nnid"
    private const val KEY_WNMCID = "wnmcid"

    // ---- iOS 客户端档案（与 USER_AGENT 一一对应）----
    const val OS = "iPhone OS"
    const val OS_VERSION = "16.2"
    const val APP_VERSION = "9.0.90"
    const val VERSION_CODE = "140"
    /** 官方是固定构建号；旧实现用当前时间戳，会让「同一设备」每次请求都变。 */
    const val BUILD_VERSION = "5038"
    const val RESOLUTION = "1170x2532"
    const val CHANNEL = "distribution"
    const val USER_AGENT = "NeteaseMusic 9.0.90/5038 (iPhone; iOS 16.2; zh_CN)"

    // ---- weapi / 网页通道档案（B 方案：浏览器身份，与登录 WebView 同源）----
    //   ⚠ 2026-11-30 修正：最初这里写的是 Windows Chrome，理由是跟 cookie 里的
    //   `os=pc / Windows osver` 对齐；但登录 WebView（`NeteaseLoginScreen.kt:238`）用的是
    //   macOS Chrome 124 ⇒ 改 Windows 等于把 web 身份换了操作系统，反而与登录来源不一致。
    //   现在 UA 与登录页**逐字一致**，且 weapi 不再往 cookie 里塞 PC 客户端的 osver/deviceId。
    const val WEB_OS = "pc"
    const val WEB_APP_VERSION = "3.1.17.204416"
    const val WEB_USER_AGENT =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val lock = Any()
    private val memory = HashMap<String, String>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var store: SharedPreferences? = null
    private var storeResolved = false

    /**
     * 在 `MeloXApplication.onCreate()` 调用一次。**只记 Context，不碰磁盘。**
     *
     * 为什么不用 EncryptedSharedPreferences：deviceId / NMTID 不是凭证（它们每次都明文
     * 发在请求头里），加密不增加任何安全性；而 keystore 初始化在冷启动主线程上是有成本
     * 的，会话 cookie 那套（`NeteaseSessionStore`）已经付过一次。这里改用普通 Prefs，
     * 且**懒到第一次真正读取时才打开**（读取发生在网络 IO 线程）。
     */
    fun install(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun resolveStore(): SharedPreferences? {
        store?.let { return it }
        synchronized(lock) {
            if (storeResolved) return store
            // ⚠ 还没 install（或进程是插件子进程）时**不锁定**：否则一次过早读取会把
            //   storeResolved 永久钉成 true，之后 install 了也再不会打开持久化 ——
            //   那就退回「每次启动换 deviceId」的老毛病，而且很难查。
            val ctx = appContext ?: return null
            storeResolved = true
            store = runCatching {
                ctx.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            }.getOrNull()
            return store
        }
    }

    /** 52 位大写十六进制，与官方客户端抓包格式一致。 */
    val deviceId: String get() = value(KEY_DEVICE_ID) { randomHex(26).uppercase() }

    /** 32 位十六进制；修复前是**每个 weapi 请求**随机一次。 */
    val nmtid: String get() = value(KEY_NMTID) { randomHex(16) }

    val ntesNuid: String get() = value(KEY_NTES_NUID) { randomHex(16) }

    /** `_ntes_nnid` = `nuid,首次生成时间戳`，之后不再变（与真实浏览器一致）。 */
    val ntesNnid: String get() = value(KEY_NTES_NNID) {
        "${ntesNuid},${System.currentTimeMillis()}"
    }

    val wnmcId: String get() = value(KEY_WNMCID) {
        "${randomAlpha(6)}.${System.currentTimeMillis()}.01.0"
    }

    /** 仅用于「设置 → 重置设备标识」：清了之后下次读取重新生成。 */
    fun reset() {
        synchronized(lock) {
            memory.clear()
            runCatching { resolveStore()?.edit()?.clear()?.apply() }
        }
    }

    /** 当前是否已有持久化 deviceId（设置页展示用，不触发创建）。 */
    fun peekDeviceId(): String? = synchronized(lock) {
        memory[KEY_DEVICE_ID] ?: resolveStore()?.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
    }

    private fun value(key: String, create: () -> String): String = synchronized(lock) {
        val cached = memory[key]
            ?: resolveStore()?.getString(key, null)?.takeIf { it.isNotBlank() }?.also { memory[key] = it }
        if (cached != null) {
            cached
        } else {
            val created = create()
            memory[key] = created
            runCatching { resolveStore()?.edit()?.putString(key, created)?.apply() }
            created
        }
    }

    private fun randomHex(count: Int): String {
        val bytes = ByteArray(count)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun randomAlpha(count: Int): String {
        val random = SecureRandom()
        val alphabet = "abcdefghijklmnopqrstuvwxyz"
        return buildString(count) { repeat(count) { append(alphabet[random.nextInt(alphabet.length)]) } }
    }
}
