package com.smartisan.music.ui.online

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.data.online.NeteaseProfile
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 选图转 JPEG（长边 ≤1080），返回字节与宽高；失败 null。 */
internal suspend fun prepareUploadJpeg(
    context: Context,
    uri: Uri,
): Triple<ByteArray, Int, Int>? = withContext(Dispatchers.IO) {
    runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            val limit = 1080
            if (longest > limit) {
                val scale = limit.toDouble() / longest
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        Triple(out.toByteArray(), bitmap.width, bitmap.height)
    }.getOrNull()
}

private val ProvinceNames = mapOf(
    110000L to "北京", 120000L to "天津", 130000L to "河北", 140000L to "山西",
    150000L to "内蒙古", 210000L to "辽宁", 220000L to "吉林", 230000L to "黑龙江",
    310000L to "上海", 320000L to "江苏", 330000L to "浙江", 340000L to "安徽",
    350000L to "福建", 360000L to "江西", 370000L to "山东", 410000L to "河南",
    420000L to "湖北", 430000L to "湖南", 440000L to "广东", 450000L to "广西",
    460000L to "海南", 500000L to "重庆", 510000L to "四川", 520000L to "贵州",
    530000L to "云南", 540000L to "西藏", 610000L to "陕西", 620000L to "甘肃",
    630000L to "青海", 640000L to "宁夏", 650000L to "新疆", 710000L to "台湾",
    810000L to "香港", 820000L to "澳门",
)

private fun regionLabel(profile: NeteaseProfile): String? {
    val province = profile.province?.let { ProvinceNames[it] }
    return province
}

private fun villageAgeLabel(createTime: Long): String {
    val created = Calendar.getInstance().apply { timeInMillis = createTime }
    val now = Calendar.getInstance()
    var years = now.get(Calendar.YEAR) - created.get(Calendar.YEAR)
    if (now.get(Calendar.DAY_OF_YEAR) < created.get(Calendar.DAY_OF_YEAR)) years--
    val month = SimpleDateFormat("yyyy年MM月", Locale.CHINA).format(createTime)
    return "${years.coerceAtLeast(0)}年(${month}创建)"
}

/**
 * 我的资料（参考图）：头像更换、昵称/性别/生日/简介真实提交
 * （user/profile/update 全量现值），背景图更换；用户ID/村龄/
 * IP属地/地区/等级有真实字段才显示，无二维码/大学/标签假行。
 */
@Composable
internal fun OnlineProfilePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by NeteaseRepository.session.collectAsState()
    var detail by remember { mutableStateOf<NeteaseProfile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editField by remember { mutableStateOf<String?>(null) } // nickname/signature/gender
    val profile = detail ?: session.profile

    fun reload() {
        scope.launch {
            NeteaseRepository.userDetail().onSuccess { detail = it }
            NeteaseRepository.refreshProfile()
        }
    }
    LaunchedEffect(Unit) { reload() }

    fun submit(
        nickname: String = profile?.nickname.orEmpty(),
        signature: String = profile?.signature.orEmpty(),
        gender: Int = profile?.gender ?: 0,
        birthday: Long = profile?.birthday ?: 0L,
        successText: String,
    ) {
        if (busy) return
        busy = true
        scope.launch {
            NeteaseRepository.updateProfile(nickname, signature, gender, birthday)
                .onSuccess {
                    detail = it
                    showOnlineToast(context, successText)
                    reload()
                }
                .onFailure {
                    showOnlineToast(context, it.message ?: "资料更新失败")
                }
            busy = false
        }
    }

    val pickAvatar = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val prepared = prepareUploadJpeg(context, uri)
            if (prepared == null) {
                showOnlineToast(context, "图片读取失败")
            } else {
                NeteaseRepository.uploadAvatar(prepared.first, prepared.second, prepared.third)
                    .onSuccess {
                        showOnlineToast(context, "头像已更换")
                        reload()
                    }
                    .onFailure { showOnlineToast(context, it.message ?: "头像更换失败") }
            }
            busy = false
        }
    }
    // 背景本地换图：存本地即时生效，不走服务端上传/同步。
    val backgroundVersion by com.smartisan.music.data.settings.MineBackgroundStore
        .version.collectAsState()
    val hasLocalBackground = remember(backgroundVersion) {
        com.smartisan.music.data.settings.MineBackgroundStore.hasLocal(context)
    }
    val pickBackground = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val prepared = prepareUploadJpeg(context, uri)
            if (prepared == null) {
                showOnlineToast(context, "图片读取失败")
            } else if (
                com.smartisan.music.data.settings.MineBackgroundStore
                    .save(context, prepared.first)
            ) {
                showOnlineToast(context, "背景图已更换")
            } else {
                showOnlineToast(context, "背景保存失败")
            }
            busy = false
        }
    }

    val pageBg =
        if (LocalMusicColors.current.isDark) LocalMusicColors.current.pageBackground
        else Color(0xFFF3F5F8)
    Column(
        Modifier.fillMaxSize().background(pageBg)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        // 头像 + 更换药丸
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NeteaseCover(
                    url = profile?.avatarUrl,
                    modifier = Modifier.size(96.dp).clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick { pickAvatar.launch("image/*") },
                        ),
                    cornerRadius = 48.dp,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(LocalMusicColors.current.surfaceCard)
                        .border(
                            0.5.dp,
                            LocalMusicColors.current.dividerSoft,
                            RoundedCornerShape(999.dp),
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick { pickAvatar.launch("image/*") },
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    OnlineText(
                        text = if (busy) "处理中…" else "更换头像",
                        size = 13,
                        weight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(26.dp))

        ProfileRow(
            label = "昵称",
            value = profile?.nickname.orEmpty(),
            arrow = true,
            onClick = { editField = "nickname" },
        )
        profile?.userId?.takeIf { it > 0L }?.let { id ->
            ProfileRow(label = "用户ID", value = id.toString(), arrow = false)
        }
        ProfileRow(
            label = "性别",
            value = when (profile?.gender) {
                1 -> "男"
                2 -> "女"
                else -> "保密"
            },
            arrow = true,
            onClick = { editField = "gender" },
        )
        ProfileRow(
            label = "个人主页背景",
            value = if (hasLocalBackground) "本地背景图 · 点击更换" else "更换背景图（本地）",
            arrow = true,
            onClick = { pickBackground.launch("image/*") },
        )
        if (hasLocalBackground) {
            ProfileRow(
                label = "清除本地背景",
                value = "恢复服务端背景图",
                arrow = true,
                onClick = {
                    com.smartisan.music.data.settings.MineBackgroundStore.clear(context)
                    showOnlineToast(context, "已恢复服务端背景图")
                },
            )
        }
        profile?.createTime?.let { created ->
            ProfileRow(label = "我的村龄", value = villageAgeLabel(created), arrow = false)
        }
        profile?.ipLocation?.takeIf { it.isNotBlank() }?.let { ip ->
            ProfileRow(label = "IP属地", value = ip, arrow = false)
        }
        ProfileDivider()
        ProfileRow(
            label = "生日",
            value = profile?.birthday?.let {
                SimpleDateFormat("yyyy-M-d", Locale.CHINA).format(it)
            } ?: "未设置",
            arrow = true,
            onClick = {
                val cal = Calendar.getInstance().apply {
                    profile?.birthday?.let { timeInMillis = it }
                }
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        val picked = Calendar.getInstance().apply {
                            set(year, month, day, 0, 0, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        submit(birthday = picked.timeInMillis, successText = "生日已更新")
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH),
                ).show()
            },
        )
        profile?.let { regionLabel(it) }?.let { region ->
            ProfileRow(label = "地区", value = region, arrow = false)
        }
        ProfileRow(
            label = "简介",
            value = profile?.signature?.takeIf { it.isNotBlank() } ?: "未设置",
            arrow = true,
            onClick = { editField = "signature" },
        )
        profile?.level?.let { level ->
            ProfileDivider()
            ProfileRow(label = "云音乐等级", value = "Lv.$level", arrow = false)
        }
        Spacer(Modifier.height(120.dp))
    }

    when (editField) {
        "nickname" -> ProfileEditDialog(
            title = "修改昵称",
            initial = profile?.nickname.orEmpty(),
            singleLine = true,
            onDismiss = { editField = null },
            onConfirm = { text ->
                editField = null
                if (text.isBlank()) {
                    showOnlineToast(context, "昵称不能为空")
                } else {
                    submit(nickname = text.trim(), successText = "昵称已更新")
                }
            },
        )
        "signature" -> ProfileEditDialog(
            title = "修改简介",
            initial = profile?.signature.orEmpty(),
            singleLine = false,
            onDismiss = { editField = null },
            onConfirm = { text ->
                editField = null
                submit(signature = text.trim(), successText = "简介已更新")
            },
        )
        "gender" -> ProfileGenderDialog(
            current = profile?.gender ?: 0,
            onDismiss = { editField = null },
            onSelect = { gender ->
                editField = null
                submit(gender = gender, successText = "性别已更新")
            },
        )
    }
}

@Composable
private fun ProfileRow(
    label: String,
    value: String,
    arrow: Boolean,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 58.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onClick),
                    )
                } else {
                    Modifier
                },
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineText(
            text = label,
            size = 16,
            color = LocalMusicColors.current.textTertiary,
            modifier = Modifier.width(110.dp),
        )
        OnlineText(
            text = value,
            size = 16,
            modifier = Modifier.weight(1f),
            align = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 2,
        )
        if (arrow) {
            Spacer(Modifier.width(6.dp))
            val color = LocalMusicColors.current.textTertiary
            Canvas(Modifier.size(16.dp)) {
                drawLine(
                    color,
                    Offset(size.width * 0.38f, size.height * 0.22f),
                    Offset(size.width * 0.66f, size.height * 0.5f),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(size.width * 0.66f, size.height * 0.5f),
                    Offset(size.width * 0.38f, size.height * 0.78f),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun ProfileDivider() {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).height(0.5.dp)
            .background(LocalMusicColors.current.dividerSoft),
    )
}

@Composable
private fun ProfileEditDialog(
    title: String,
    initial: String,
    singleLine: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(18.dp),
        ) {
            OnlineText(text = title, size = 16, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(LocalMusicColors.current.surfaceRaised)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = if (singleLine) 24.dp else 72.dp),
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        color = LocalMusicColors.current.textPrimary,
                        fontSize = 15.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProfileDialogButton("取消", LocalMusicColors.current.textPrimary, Modifier.weight(1f), onClick = onDismiss)
                ProfileDialogButton(
                    "保存",
                    Color.White,
                    Modifier.weight(1f),
                    background = LocalMusicColors.current.playingRed,
                ) { onConfirm(text) }
            }
        }
    }
}

@Composable
private fun ProfileGenderDialog(
    current: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
        ) {
            listOf(1 to "男", 2 to "女", 0 to "保密").forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick { onSelect(value) },
                        )
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnlineText(
                        text = label,
                        size = 16,
                        color = if (value == current) {
                            LocalMusicColors.current.playingRed
                        } else {
                            LocalMusicColors.current.textPrimary
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (value == current) {
                        OnlineText(
                            text = "✓",
                            size = 16,
                            color = LocalMusicColors.current.playingRed,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileDialogButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    background: Color? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background ?: LocalMusicColors.current.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = color,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
    }
}
