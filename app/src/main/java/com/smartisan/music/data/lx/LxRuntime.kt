package com.smartisan.music.data.lx

import android.util.Base64
import android.util.Log
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.JSFunction
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.QuickJSContext
import com.whl.quickjs.wrapper.QuickJSObject
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * LX 自定义音源运行时（契约对齐 Lyra 的 lxuser 实现，适配本 App）：
 * - globalThis.lx.EVENT_NAMES / request / send / on、utils.crypto / buffer、
 *   currentScriptInfo、console、setTimeout、fetch（同步桥）。
 * - 脚本独占一条守护线程 + QuickJS context；内存/栈上限；eval/Function 动态
 *   执行禁用；无文件/系统访问面。
 * - HTTP 只走 [LxHttpGuard] 公网校验，单请求超时、响应大小上限、每次动作
 *   请求数上限；脚本崩溃/超时只废弃该运行时，不拖垮播放。
 */
internal class LxRuntime private constructor() : Closeable {

    private val lane = LxLane()
    private lateinit var context: QuickJSContext
    private val requestHandlers = mutableListOf<JSFunction>()
    private val sourceQualities = mutableMapOf<String, List<String>>()
    private val sourceActions = mutableMapOf<String, Set<String>>()
    // 声明快照：supports*/qualityFor 不进 lane 排队（解析中切歌时 lane 被
    // 长动作占住，排队超时会误标 broken 并反复重建运行时）。
    @Volatile private var qualitiesSnapshot: Map<String, List<String>> = emptyMap()
    @Volatile private var actionsSnapshot: Map<String, Set<String>> = emptyMap()
    private val timers = ConcurrentHashMap<Int, Pair<Long, JSCallFunction>>()
    private var nextTimerId = 1
    private var initedSent = false
    private var loaded = false
    private val closed = AtomicBoolean(false)

    @Volatile private var httpBudget = AtomicInteger(MaxRequestsPerAction)

    init {
        try {
            lane.call {
                QuickJSLoader.init()
                context =
                    QuickJSContext.create().also {
                        it.setMemoryLimit(32 * 1024 * 1024)
                        it.setMaxStackSize(256 * 1024)
                    }
                installGlobals()
            }
        } catch (error: Throwable) {
            lane.close { if (::context.isInitialized) runCatching { context.close() } }
            throw error
        }
    }

    fun load(source: String, metadata: LxScriptMetadata) {
        lane.call {
            if (loaded) return@call
            httpBudget = AtomicInteger(MaxRequestsPerAction * 2)
            context.evaluate("var module = { exports: {} }; var exports = module.exports;", "lx-module.js")
            context.globalObject.getJSObjectProperty("lx")
                ?.getJSObjectProperty("currentScriptInfo")
                ?.apply {
                    setProperty("name", metadata.name.orEmpty())
                    setProperty("version", metadata.version.orEmpty())
                    setProperty("author", metadata.author.orEmpty())
                    setProperty("description", metadata.description.orEmpty())
                    setProperty("rawScript", source)
                }
            context.evaluate(source, "lx-user.js")
            drainInitialization()
            loaded = true
        }
    }

    fun supportsSource(source: String): Boolean {
        val declared = qualitiesSnapshot.keys + actionsSnapshot.keys
        return declared.isEmpty() || source in declared
    }

    /**
     * 脚本 inited 实际声明的渠道（声明了 musicUrl 动作的）。
     * 未声明任何渠道时为空——搜索渠道列表只认真实声明，不猜。
     */
    fun declaredSources(): Set<String> {
        val declared = qualitiesSnapshot.keys + actionsSnapshot.keys
        return declared.filter { source ->
            val actions = actionsSnapshot[source]
            actions == null || "musicUrl" in actions
        }.toSet()
    }

    fun supportsAction(source: String, action: String): Boolean =
        actionsSnapshot.isEmpty() || action in actionsSnapshot[source].orEmpty()

    fun qualityFor(source: String, requested: String): String =
        negotiateLxQuality(qualitiesSnapshot[source].orEmpty(), requested)

    /** 脚本 inited 为该渠道实际声明的音质档位（未声明为空，不猜）。 */
    fun declaredQualities(source: String): List<String> =
        qualitiesSnapshot[source].orEmpty()

    /**
     * 调用脚本动作。musicUrl 返回 String 或 {url, headers} 的 Map；
     * lyric 返回 Map（lyric/tlyric 等）或 String；pic 返回 String。
     */
    fun callAction(action: String, source: String, type: String, musicInfo: Map<String, Any?>): Any? {
        return lane.call {
            httpBudget = AtomicInteger(MaxRequestsPerAction)
            val info = mapOf("type" to type, "musicInfo" to musicInfo)
            val requestArg =
                createJsObject(mapOf("source" to source, "action" to action, "info" to info))
            val handler = requestHandlers.firstOrNull()
            val returned =
                if (handler != null) {
                    if (sourceActions.isNotEmpty() && action !in sourceActions[source].orEmpty()) {
                        throw IllegalStateException("LX 脚本未声明 $source/$action")
                    }
                    handler.call(requestArg)
                } else {
                    val global = context.globalObject
                    val function =
                        global.getJSFunctionProperty(action)
                            ?: global.getJSObjectProperty("module")
                                ?.getJSObjectProperty("exports")
                                ?.getJSFunctionProperty(action)
                            ?: throw IllegalStateException("LX 脚本未注册 request 处理器")
                    function.call(createJsObject(musicInfo), type)
                }
            val resultRef = AtomicReference<Any?>()
            val errorRef = AtomicReference<Throwable?>()
            val done = CountDownLatch(1)
            settle(
                returned,
                onSuccess = {
                    resultRef.set(it)
                    done.countDown()
                },
                onError = {
                    errorRef.set(it)
                    done.countDown()
                },
            )
            drainUntil(done)
            errorRef.get()?.let { throw it }
            when (val resolved = resultRef.get()) {
                is QuickJSObject -> resolved.safeToMap()
                else -> resolved
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        lane.close { if (::context.isInitialized) runCatching { context.close() } }
    }

    // ---- globals ----

    private fun installGlobals() {
        val console = context.createNewJSObject()
        listOf("log", "info", "debug", "warn", "error").forEach { name ->
            console.setProperty(
                name,
                JSCallFunction { args ->
                    Log.d(
                        ScriptTag,
                        args.joinToString(" ") { it?.toString().orEmpty() }.take(400),
                    )
                    null
                },
            )
        }
        context.globalObject.setProperty("console", console)

        context.globalObject.setProperty(
            "setTimeout",
            JSCallFunction { args ->
                val callback = args.firstOrNull() as? JSFunction ?: return@JSCallFunction 0
                val delayMs = (args.getOrNull(1) as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                if (timers.size >= MaxPendingTimers) return@JSCallFunction 0
                val params = args.drop(2)
                val id = nextTimerId++
                timers[id] =
                    (System.currentTimeMillis() + delayMs) to
                        JSCallFunction { callback.call(*params.toTypedArray()) }
                id
            },
        )
        context.globalObject.setProperty(
            "clearTimeout",
            JSCallFunction { args ->
                (args.firstOrNull() as? Number)?.toInt()?.let(timers::remove)
                null
            },
        )

        // fetch 同步桥：脚本线程内阻塞执行，返回 JSON 字符串给 JS 包装层。
        context.globalObject.setProperty(
            "__smrFetchSync",
            JSCallFunction { args ->
                val requestJson = args.firstOrNull()?.toString().orEmpty()
                try {
                    val request = JSONObject(requestJson)
                    val headers = mutableMapOf<String, String>()
                    request.optJSONObject("headers")?.let { obj ->
                        obj.keys().forEach { key -> headers[key] = obj.optString(key) }
                    }
                    val response =
                        executeHttp(
                            url = request.optString("url"),
                            method = request.optString("method", "GET"),
                            headers = headers,
                            body =
                                if (request.isNull("body")) null else request.optString("body"),
                            timeoutMs = request.optLong("timeout", 0L),
                        )
                    JSONObject()
                        .put("status", response.status)
                        .put("headers", JSONObject(response.headers))
                        .put("body", response.body)
                        .toString()
                } catch (error: Exception) {
                    JSONObject().put("error", error.message ?: "fetch failed").toString()
                }
            },
        )
        context.evaluate(FetchWrapperJs, "lx-fetch.js")

        val lx = context.createNewJSObject()
        val eventNames =
            context.createNewJSObject().apply {
                setProperty("request", "request")
                setProperty("inited", "inited")
                setProperty("updateAlert", "updateAlert")
            }
        lx.setProperty("EVENT_NAMES", eventNames)
        lx.setProperty(
            "request",
            JSCallFunction { args ->
                val url = args.getOrNull(0)?.toString().orEmpty()
                val options = (args.getOrNull(1) as? QuickJSObject)?.safeToMap().orEmpty()
                val callback = args.getOrNull(2) as? JSFunction
                if (callback != null) {
                    // 同步执行后回调：drain 循环里 promise 随之 settle。
                    try {
                        val headers =
                            (options["headers"] as? Map<*, *>)
                                ?.entries
                                ?.associate { it.key.toString() to it.value.toString() }
                                .orEmpty()
                        val body =
                            when (val raw = options["body"] ?: options["data"]) {
                                null -> null
                                is String -> raw
                                is Map<*, *> -> JSONObject(raw.toStringKeyed()).toString()
                                is List<*> -> JSONArray(raw).toString()
                                else -> raw.toString()
                            }
                        val response =
                            executeHttp(
                                url = url,
                                method = options["method"]?.toString() ?: "GET",
                                headers = headers,
                                body = body,
                                timeoutMs = (options["timeout"] as? Number)?.toLong() ?: 0L,
                            )
                        val result =
                            createJsObject(
                                mapOf(
                                    "statusCode" to response.status,
                                    "statusMessage" to "",
                                    "headers" to response.headers,
                                    "body" to parseBodyMaybeJson(response.body),
                                )
                            )
                        callback.call(null, result)
                    } catch (error: Exception) {
                        callback.call(
                            context.evaluate(
                                "new Error(${JSONObject.quote(error.message ?: "request failed")})"
                            ),
                            null,
                        )
                    }
                }
                JSCallFunction { null }
            },
        )
        lx.setProperty(
            "on",
            JSCallFunction { args ->
                val event = args.getOrNull(0)?.toString().orEmpty()
                val handler = args.getOrNull(1) as? JSFunction
                if (event != "request") {
                    return@JSCallFunction context.evaluate(
                        "Promise.reject(new Error('unsupported event'))"
                    )
                }
                if (handler != null) requestHandlers.add(handler)
                context.evaluate("Promise.resolve()")
            },
        )
        lx.setProperty(
            "send",
            JSCallFunction { args ->
                when (args.firstOrNull()?.toString().orEmpty()) {
                    "inited" -> {
                        if (!initedSent) {
                            initedSent = true
                            recordSourceQualities(args.getOrNull(1))
                        }
                        context.evaluate("Promise.resolve()")
                    }
                    "updateAlert" -> context.evaluate("Promise.resolve()")
                    else ->
                        context.evaluate("Promise.reject(new Error('unsupported event'))")
                }
            },
        )
        lx.setProperty("utils", createUtils())
        lx.setProperty("currentScriptInfo", context.createNewJSObject())
        lx.setProperty("version", "2.0.0")
        lx.setProperty("env", "mobile")
        context.globalObject.setProperty("lx", lx)

        context.evaluate(
            """
            (function() {
              'use strict';
              globalThis.eval = function() { throw new Error('eval is not available') };
              delete globalThis.java; delete globalThis.Java;
              delete globalThis.JNI; delete globalThis.importClass; delete globalThis.importPackage;
              try {
                Object.defineProperty(globalThis, 'lx', {
                  value: globalThis.lx, writable: false, configurable: false, enumerable: true
                });
              } catch (e) {}
            })()
            """.trimIndent(),
            "lx-lockdown.js",
        )
    }

    private fun createUtils(): JSObject {
        val utils = context.createNewJSObject()
        val crypto = context.createNewJSObject()
        crypto.setProperty(
            "md5",
            JSCallFunction { args ->
                MessageDigest.getInstance("MD5")
                    .digest(args.firstOrNull()?.toString().orEmpty().toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            },
        )
        crypto.setProperty(
            "randomBytes",
            JSCallFunction { args ->
                val size = (args.firstOrNull() as? Number)?.toInt()?.coerceIn(0, 65_536) ?: 0
                jsBytes(ByteArray(size) { (Math.random() * 256).toInt().toByte() })
            },
        )
        crypto.setProperty(
            "aesEncrypt",
            JSCallFunction { args ->
                val data = Base64.decode(lxBase64(args.getOrNull(0)), Base64.DEFAULT)
                val mode = args.getOrNull(1)?.toString().orEmpty()
                val key = Base64.decode(lxBase64(args.getOrNull(2)), Base64.DEFAULT)
                val iv = Base64.decode(lxBase64(args.getOrNull(3)), Base64.DEFAULT)
                val transformation =
                    when (mode) {
                        "aes-128-cbc" -> "AES/CBC/PKCS7Padding"
                        "aes-128-ecb" -> "AES/ECB/NoPadding"
                        else -> throw IllegalArgumentException("Unsupported AES mode: $mode")
                    }
                val encrypted =
                    Cipher.getInstance(transformation)
                        .apply {
                            if (transformation.contains("CBC")) {
                                val paddedIv = ByteArray(16)
                                iv.copyInto(paddedIv, endIndex = minOf(iv.size, 16))
                                init(
                                    Cipher.ENCRYPT_MODE,
                                    SecretKeySpec(key, "AES"),
                                    IvParameterSpec(paddedIv),
                                )
                            } else {
                                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
                            }
                        }
                        .doFinal(data)
                jsBytes(encrypted)
            },
        )
        crypto.setProperty(
            "rsaEncrypt",
            JSCallFunction { args ->
                val data = Base64.decode(lxBase64(args.getOrNull(0)), Base64.DEFAULT)
                val keyText =
                    args.getOrNull(1)?.toString()
                        ?.replace("-----BEGIN PUBLIC KEY-----", "")
                        ?.replace("-----END PUBLIC KEY-----", "")
                        .orEmpty()
                val key =
                    KeyFactory.getInstance("RSA")
                        .generatePublic(
                            X509EncodedKeySpec(Base64.decode(keyText.trim(), Base64.DEFAULT))
                        )
                jsBytes(
                    Cipher.getInstance("RSA/ECB/NoPadding")
                        .apply { init(Cipher.ENCRYPT_MODE, key) }
                        .doFinal(data)
                )
            },
        )
        utils.setProperty("crypto", crypto)

        val buffer = context.createNewJSObject()
        buffer.setProperty(
            "from",
            JSCallFunction { args -> jsBytes(bytesOf(args.getOrNull(0), args.getOrNull(1)?.toString())) },
        )
        buffer.setProperty(
            "bufToString",
            JSCallFunction { args ->
                val data = bytesOf(args.getOrNull(0))
                when (args.getOrNull(1)?.toString()) {
                    "hex" -> data.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    "base64" -> Base64.encodeToString(data, Base64.NO_WRAP)
                    "binary" -> jsBytes(data)
                    else -> data.toString(Charsets.UTF_8)
                }
            },
        )
        utils.setProperty("buffer", buffer)
        return utils
    }

    // ---- HTTP ----

    private data class HttpResult(
        val status: Int,
        val headers: Map<String, String>,
        val body: String,
    )

    private fun executeHttp(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Long = 0L,
    ): HttpResult {
        val effectiveTimeoutMs =
            if (timeoutMs > 0) timeoutMs.coerceIn(1_000L, HttpTimeoutMs.toLong()).toInt()
            else HttpTimeoutMs
        if (httpBudget.decrementAndGet() < 0) {
            throw IllegalStateException("LX 脚本请求数超限")
        }
        var currentUrl = url
        var currentMethod = method.uppercase()
        var currentBody = body
        repeat(MaxRedirects + 1) { hop ->
            if (!LxHttpGuard.isAllowedUrl(currentUrl)) {
                throw IllegalArgumentException("LX 脚本请求了非公网地址")
            }
            val connection = URL(currentUrl).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = effectiveTimeoutMs
                connection.readTimeout = effectiveTimeoutMs
                connection.instanceFollowRedirects = false
                connection.requestMethod = currentMethod
                var hasUserAgent = false
                headers.forEach { (name, value) ->
                    if (name.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
                    if (!name.equals("Host", ignoreCase = true)) {
                        runCatching { connection.setRequestProperty(name, value) }
                    }
                }
                if (!hasUserAgent) connection.setRequestProperty("User-Agent", LxUserAgent)
                val bodyToSend = currentBody
                if (bodyToSend != null && currentMethod in setOf("POST", "PUT", "PATCH")) {
                    connection.doOutput = true
                    if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                        connection.setRequestProperty(
                            "Content-Type",
                            "application/json; charset=utf-8",
                        )
                    }
                    connection.outputStream.use { it.write(bodyToSend.toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                if (status in 301..308 && status != 304) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank() || hop == MaxRedirects) {
                        throw IllegalStateException("LX 请求重定向异常")
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    if (status == 303 || ((status == 301 || status == 302) && currentMethod == "POST")) {
                        currentMethod = "GET"
                        currentBody = null
                    }
                    return@repeat
                }
                val stream =
                    if (status >= 400) connection.errorStream else connection.inputStream
                val contentType = connection.contentType.orEmpty().lowercase()
                val isAudioBody = contentType.startsWith("audio/") ||
                    contentType == "application/octet-stream"
                val bytes =
                    if (currentMethod == "HEAD" || isAudioBody) {
                        // 脚本验真只需状态/类型/大小头；读完整首歌会拖慢数秒。
                        stream?.close(); ByteArray(0)
                    } else stream?.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        val out = java.io.ByteArrayOutputStream()
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            if (out.size() > MaxHttpBodyBytes) {
                                throw IllegalStateException("LX 响应过大")
                            }
                        }
                        out.toByteArray()
                    } ?: ByteArray(0)
                val responseHeaders = linkedMapOf<String, String>()
                connection.headerFields.forEach { (name, values) ->
                    if (name != null && values.isNotEmpty()) {
                        responseHeaders[name.lowercase()] = values.joinToString(", ")
                    }
                }
                return HttpResult(status, responseHeaders, bytes.toString(Charsets.UTF_8))
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("LX 请求重定向过多")
    }

    private fun parseBodyMaybeJson(body: String): Any? {
        val trimmed = body.trim()
        return runCatching {
                when {
                    trimmed.startsWith("{") -> JSONObject(trimmed).toHostValue()
                    trimmed.startsWith("[") -> JSONArray(trimmed).toHostValue()
                    else -> body
                }
            }
            .getOrDefault(body)
    }

    // ---- sources / settle / drain ----

    private fun recordSourceQualities(value: Any?) {
        // safeToMap 已把嵌套对象归一化成 Map/List，这里按归一化形状解析
        // （旧写法按 QuickJSObject 取 sources 恒失败，声明从未记录下来）。
        val data = (value as? QuickJSObject)?.safeToMap() ?: return
        val sources = data["sources"] as? Map<*, *> ?: return
        sources.forEach { (rawName, rawInfo) ->
            val name = rawName?.toString() ?: return@forEach
            if (name !in LxSources) return@forEach
            val info = rawInfo as? Map<*, *> ?: return@forEach
            if (info["type"]?.toString() != "music") return@forEach
            val qualities =
                ((info["qualitys"] as? List<*>)?.mapNotNull { it?.toString() }
                        ?: emptyList())
                    .filter { it in LxQualityOrder }
            val actions =
                ((info["actions"] as? List<*>)?.mapNotNull { it?.toString() }
                        ?: emptyList())
                    .filter { it in LxActions }
            if (qualities.isNotEmpty()) sourceQualities[name] = qualities
            if (actions.isNotEmpty()) sourceActions[name] = actions.toSet()
        }
        qualitiesSnapshot = sourceQualities.toMap()
        actionsSnapshot = sourceActions.toMap()
    }

    private fun settle(
        value: Any?,
        onSuccess: (Any?) -> Unit,
        onError: (Throwable) -> Unit,
        depth: Int = 0,
    ) {
        if (depth > 32) {
            onError(IllegalStateException("LX promise 链过深"))
            return
        }
        if (value !is QuickJSObject) {
            onSuccess(value)
            return
        }
        val then = runCatching { value.getJSFunctionProperty("then") }.getOrNull()
        if (then == null) {
            onSuccess(value)
            return
        }
        val resolve =
            JSCallFunction { args ->
                settle(args.firstOrNull(), onSuccess, onError, depth + 1)
                null
            }
        val reject =
            JSCallFunction { args ->
                onError(
                    IllegalStateException(
                        (args.firstOrNull() as? QuickJSObject)?.safeToMap()?.get("message")?.toString()
                            ?: args.firstOrNull()?.toString()
                            ?: "LX 脚本执行失败"
                    )
                )
                null
            }
        runCatching { then.call(resolve, reject) }.onFailure(onError)
    }

    private fun drainUntil(done: CountDownLatch) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ActionTimeoutMs)
        while (System.nanoTime() < deadline) {
            if (done.count == 0L) return
            dispatchTimers()
            runCatching { context.evaluate("void 0") }
            if (done.count == 0L) return
            Thread.sleep(5)
        }
        if (done.count != 0L) throw TimeoutException("LX 脚本动作超时")
    }

    private fun drainInitialization() {
        val deadline = System.currentTimeMillis() + InitDrainTimeoutMs
        var idleSince = System.currentTimeMillis()
        while (System.currentTimeMillis() < deadline) {
            dispatchTimers()
            runCatching { context.evaluate("void 0") }
            if (requestHandlers.isNotEmpty()) return
            if (timers.isNotEmpty()) {
                idleSince = System.currentTimeMillis()
            } else if (System.currentTimeMillis() - idleSince >= InitIdleGraceMs) {
                return
            }
            Thread.sleep(5)
        }
    }

    private fun dispatchTimers() {
        val now = System.currentTimeMillis()
        timers.filterValues { it.first <= now }.keys.toList().forEach { id ->
            timers.remove(id)?.second?.call()
        }
    }

    // ---- value conversion ----

    private fun createJsObject(data: Map<String, Any?>): QuickJSObject =
        context.evaluate("(${JSONObject(data.toJsonMap()).toString()})") as QuickJSObject

    private fun Map<String, Any?>.toJsonMap(): Map<String, Any?> =
        mapValues { (_, value) ->
            when (value) {
                is Map<*, *> -> value.toStringKeyed().toJsonMap()
                is List<*> ->
                    JSONArray(
                        value.map {
                            when (it) {
                                is Map<*, *> -> JSONObject(it.toStringKeyed().toJsonMap())
                                else -> it ?: JSONObject.NULL
                            }
                        }
                    )
                null -> JSONObject.NULL
                else -> value
            }
        }

    private fun Map<*, *>.toStringKeyed(): Map<String, Any?> =
        entries.associate { it.key.toString() to it.value }

    private fun QuickJSObject.safeToMap(): Map<String, Any?> =
        try {
            @Suppress("UNCHECKED_CAST")
            (toMap() as Map<String, Any?>).mapValues { (_, value) -> normalizeHostValue(value) }
        } catch (error: StackOverflowError) {
            emptyMap()
        } catch (error: Throwable) {
            emptyMap()
        }

    private fun normalizeHostValue(value: Any?, depth: Int = 0): Any? =
        when {
            depth > 32 -> null
            value is QuickJSObject ->
                runCatching { value.safeToMap() }.getOrDefault(emptyMap())
            value is Map<*, *> ->
                value.entries.associate { it.key.toString() to normalizeHostValue(it.value, depth + 1) }
            value is List<*> -> value.map { normalizeHostValue(it, depth + 1) }
            else -> value
        }

    private fun JSONObject.toHostValue(depth: Int = 0): Map<String, Any?> =
        if (depth > 32) {
            emptyMap()
        } else {
            keys().asSequence().associateWith { key -> jsonValue(opt(key), depth + 1) }
        }

    private fun JSONArray.toHostValue(depth: Int = 0): List<Any?> =
        if (depth > 32) {
            emptyList()
        } else {
            (0 until minOf(length(), 10_000)).map { jsonValue(opt(it), depth + 1) }
        }

    private fun jsonValue(value: Any?, depth: Int): Any? =
        when {
            depth > 32 -> null
            value == JSONObject.NULL -> null
            value is JSONObject -> value.toHostValue(depth)
            value is JSONArray -> value.toHostValue(depth)
            else -> value
        }

    // QuickJS wrapper 不支持把 Java List 作为 JSCallFunction 返回值
    // （Unsupported Java type java.util.ArrayList），字节数组必须
    // 以 JS 数组对象返回，否则用 utils.buffer/crypto 的脚本整线失败。
    private fun jsBytes(bytes: ByteArray): Any =
        context.evaluate(
            bytes.joinToString(",", "[", "]") { (it.toInt() and 0xff).toString() },
        )

    private fun lxBase64(value: Any?): String =
        when (value) {
            is String -> value
            is QuickJSObject -> Base64.encodeToString(bytesOf(value), Base64.NO_WRAP)
            else -> ""
        }

    private fun bytesOf(value: Any?, encoding: String? = null): ByteArray =
        when (value) {
            is String ->
                when (encoding) {
                    "hex" ->
                        value.chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
                    "base64" -> runCatching { Base64.decode(value, Base64.DEFAULT) }.getOrDefault(ByteArray(0))
                    else -> value.toByteArray(Charsets.UTF_8)
                }
            is QuickJSObject ->
                runCatching {
                        value.toArray().mapNotNull { (it as? Number)?.toByte() }.toByteArray()
                    }
                    .getOrDefault(ByteArray(0))
            is List<*> -> value.mapNotNull { (it as? Number)?.toByte() }.toByteArray()
            else -> ByteArray(0)
        }

    companion object {
        private const val ScriptTag = "SmrLxScript"
        private const val HttpTimeoutMs = 6_000
        private const val ActionTimeoutMs = 15_000L
        private const val InitDrainTimeoutMs = 12_000L
        private const val InitIdleGraceMs = 250L
        private const val MaxHttpBodyBytes = 8 * 1024 * 1024
        private const val MaxRequestsPerAction = 24
        private const val MaxPendingTimers = 128
        private const val MaxRedirects = 5
        private const val LxUserAgent =
            "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/69.0.3497.100 Safari/537.36"

        internal val LxSources = setOf("kw", "kg", "tx", "wy", "mg")
        internal val LxActions = listOf("musicUrl", "lyric", "pic")
        internal val LxQualityOrder =
            listOf("128k", "320k", "flac", "flac24bit", "hires", "atmos", "atmos_plus", "master")

        private val sessions = ConcurrentHashMap<String, LxRuntime>()
        private val loadLocks = ConcurrentHashMap<String, Any>()

        /** 每脚本一个常驻运行时；超时/崩溃后废弃，下次重建。 */
        fun session(
            id: String,
            source: String,
            metadata: LxScriptMetadata,
            laneKey: String = "",
        ): LxRuntime {
            val key = if (laneKey.isBlank()) id else "$id|$laneKey"
            sessions[key]?.takeUnless { it.closed.get() || it.lane.isBroken() }?.let { return it }
            val lock = loadLocks.computeIfAbsent(key) { Any() }
            return synchronized(lock) {
                sessions[key]?.takeUnless { it.closed.get() || it.lane.isBroken() }
                    ?.let { return@synchronized it }
                sessions.remove(key)?.close()
                val runtime = LxRuntime()
                try {
                    runtime.load(source, metadata)
                } catch (error: Throwable) {
                    runtime.close()
                    throw error
                }
                sessions[key] = runtime
                runtime
            }
        }

        fun evict(id: String) {
            sessions.keys.filter { it == id || it.startsWith("$id|") }
                .forEach { sessions.remove(it)?.close() }
        }
    }
}

/** 请求音质协商：取声明中不高于请求的最高档；未声明则原样请求。 */
internal fun negotiateLxQuality(supported: List<String>, requested: String): String {
    if (supported.isEmpty() || requested in supported) return requested
    val requestedIndex = LxRuntime.LxQualityOrder.indexOf(requested)
    if (requestedIndex < 0) return requested
    return LxRuntime.LxQualityOrder.asReversed().firstOrNull {
        it in supported && LxRuntime.LxQualityOrder.indexOf(it) <= requestedIndex
    } ?: requested
}

/**
 * 脚本独占线程道：QuickJS context 全生命周期绑创建线程；
 * 调用超时标记 broken，后续快速失败，调用方废弃整个运行时。
 */
internal class LxLane {
    private val closing = AtomicBoolean(false)
    private val broken = AtomicBoolean(false)
    @Volatile private var owner: Thread? = null
    private val executor =
        ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(16)) { task ->
            Thread(
                    {
                        owner = Thread.currentThread()
                        task.run()
                    },
                    "smr-lx-js",
                )
                .apply { isDaemon = true }
        }

    fun isBroken(): Boolean = broken.get()

    fun <T> call(timeoutMs: Long = 30_000L, block: () -> T): T {
        check(!closing.get()) { "LX 运行时已关闭" }
        check(!broken.get()) { "LX 脚本此前超时" }
        if (Thread.currentThread() === owner) return block()
        val future =
            try {
                executor.submit<T> { block() }
            } catch (error: RejectedExecutionException) {
                throw IllegalStateException("LX 脚本忙碌", error)
            }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (error: TimeoutException) {
            broken.set(true)
            // 不中断正在跑 native QuickJS 的线程（中断可能 native 崩溃闪退）；
            // broken 已标记，后续快速失败，旧运行时由 session() 废弃重建。
            future.cancel(false)
            throw error
        } catch (error: ExecutionException) {
            throw error.cause ?: error
        } catch (error: InterruptedException) {
            future.cancel(false)
            Thread.currentThread().interrupt()
            throw error
        }
    }

    fun close(cleanup: () -> Unit) {
        if (!closing.compareAndSet(false, true)) return
        if (Thread.currentThread() === owner) {
            try {
                cleanup()
            } finally {
                executor.shutdown()
            }
        } else {
            runCatching { executor.execute(cleanup) }
            executor.shutdown()
        }
    }
}

private const val FetchWrapperJs =
    """
(function() {
  globalThis.fetch = function(input, init) {
    return new Promise(function(resolve, reject) {
      try {
        var url = typeof input === 'string' ? input : (input && input.url) || '';
        if (!url) throw new TypeError('fetch url is required');
        var headers = {};
        if (init && init.headers) {
          if (typeof init.headers.forEach === 'function') {
            init.headers.forEach(function(value, name) { headers[name.toLowerCase()] = value; });
          } else {
            for (var name in init.headers) headers[String(name).toLowerCase()] = init.headers[name];
          }
        }
        var payload = JSON.stringify({
          url: url,
          method: (init && init.method) || 'GET',
          headers: headers,
          body: (init && typeof init.body === 'string') ? init.body
            : (init && init.body != null && typeof init.body === 'object')
              ? JSON.stringify(init.body) : null
        });
        var response = JSON.parse(globalThis.__smrFetchSync(payload));
        if (response.error) throw new Error(response.error);
        var headerMap = response.headers || {};
        resolve({
          ok: response.status >= 200 && response.status < 300,
          status: response.status,
          statusText: '',
          url: url,
          headers: {
            get: function(name) { return headerMap[String(name).toLowerCase()] || null; },
            has: function(name) { return !!headerMap[String(name).toLowerCase()]; }
          },
          text: function() { return Promise.resolve(response.body || ''); },
          json: function() { return Promise.resolve(JSON.parse(response.body || 'null')); }
        });
      } catch (error) { reject(error); }
    });
  };
})()
"""
