package com.todoforce.app.ui.importscreen

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.theme.WeekendRed

/**
 * 导入页（T5）：SAF 选文件 / 粘贴文本 / 宽松模式 / 标准化预览 / 草稿核对表 / 批量入库。
 * Pad 双栏、手机上下堆叠。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ImportScreen(
    state: ImportUiState,
    isPad: Boolean,
    onTextChange: (String) -> Unit,
    onFilePicked: (Uri, String) -> Unit,
    onLooseChange: (Boolean) -> Unit,
    onToggleRow: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onEditTitle: (Int, String) -> Unit,
    onEditDate: (Int, String) -> Unit,
    onEditTime: (Int, String) -> Unit,
    onEditNote: (Int, String) -> Unit,
    onEditPriority: (Int, Priority) -> Unit,
    onEditRepeat: (Int, RepeatType) -> Unit,
    onCommit: () -> Unit,
    onOcrImages: (List<Uri>) -> Unit = {},
    onAiEnhance: () -> Unit = {},
    aiConfigured: Boolean = false,
    aiSummary: String = "",
    onOpenAiSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var previewImage by remember { mutableStateOf<Uri?>(null) }

    // 只接受文本类 MIME：图片等二进制文件不再出现在选择器里
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        onFilePicked(uri, queryDisplayName(context, uri))
    }

    // N1：拍照识别（系统相机，无需 CAMERA 权限）
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) onOcrImages(listOf(uri))
    }
    // N1：相册识别（Photo Picker，无需存储权限）
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris -> if (uris.isNotEmpty()) onOcrImages(uris) }

    val takePhoto: () -> Unit = {
        val uri = createCameraUri(context)
        cameraUri = uri
        cameraLauncher.launch(uri)
    }
    val pickPhoto: () -> Unit = {
        galleryLauncher.launch(
            androidx.activity.result.PickVisualMediaRequest(
                ActivityResultContracts.PickVisualMedia.ImageOnly
            )
        )
    }

    Column(
        modifier
            .fillMaxSize()
            // G3：键盘弹出时把内容整体上让，避免输入框抬起遮住草稿区
            .imePadding()
            .padding(horizontal = if (isPad) 28.dp else 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("导入待办", fontSize = if (isPad) 24.sp else 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "支持 .todo / .txt / .md（UTF-8，≤2MB），也可直接粘贴文本",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.rows.isNotEmpty()) {
                Text(
                    "已选 ${state.selectedCount}/${state.rows.size}",
                    fontSize = 11.sp,
                    color = Teal,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (isPad) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(0.42f)) {
                    EntryPane(
                        state = state,
                        onPickFile = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
                        onPaste = { showPaste = true },
                        onLooseChange = onLooseChange,
                        onTextChange = onTextChange,
                        onTakePhoto = takePhoto,
                        onPickPhoto = pickPhoto,
                        onAiEnhance = onAiEnhance,
                        aiConfigured = aiConfigured,
                        aiSummary = aiSummary,
                        onOpenAiSettings = onOpenAiSettings,
                        onPreviewImage = { previewImage = it },
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(0.58f)) {
                    DraftPane(
                        state = state,
                        onToggleRow = onToggleRow,
                        onToggleAll = onToggleAll,
                        onEditTitle = onEditTitle,
                        onEditDate = onEditDate,
                        onEditTime = onEditTime,
                        onEditNote = onEditNote,
                        onEditPriority = onEditPriority,
                        onEditRepeat = onEditRepeat,
                        onCommit = onCommit,
                    )
                }
            }
        } else {
            // G3：键盘弹出后仍可滚动查看草稿表，聚焦的输入行自动滚入可视区
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imeNestedScroll()) {
                EntryPane(
                    state = state,
                    onPickFile = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
                    onPaste = { showPaste = true },
                    onLooseChange = onLooseChange,
                    onTextChange = onTextChange,
                    onTakePhoto = takePhoto,
                    onPickPhoto = pickPhoto,
                    onAiEnhance = onAiEnhance,
                    aiConfigured = aiConfigured,
                    aiSummary = aiSummary,
                    onOpenAiSettings = onOpenAiSettings,
                    onPreviewImage = { previewImage = it },
                )
                Spacer(Modifier.height(16.dp))
                DraftPane(
                    state = state,
                    onToggleRow = onToggleRow,
                    onToggleAll = onToggleAll,
                    onEditTitle = onEditTitle,
                    onEditDate = onEditDate,
                    onEditTime = onEditTime,
                    onEditNote = onEditNote,
                    onEditPriority = onEditPriority,
                    onEditRepeat = onEditRepeat,
                    onCommit = onCommit,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPaste) {
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("粘贴导入文本") },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("可先复制一段文字，再点右侧一键读入", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                val text = clipboard.getText()?.text
                                if (!text.isNullOrBlank()) pasteText = text
                            },
                            modifier = Modifier.testTag("paste_from_clipboard"),
                        ) { Text("读取剪贴板", fontSize = 11.sp, color = Teal) }
                    }
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                        placeholder = { Text("任务名 | 日期 | 时间 | 优先级 | 重复 | 备注") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onTextChange(pasteText)
                    pasteText = ""
                    showPaste = false
                }) { Text("解析") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("取消") } },
        )
    }

    // V2.2：点击缩略图查看原图，便于和识别结果逐字对照
    previewImage?.let { uri ->
        Dialog(onDismissRequest = { previewImage = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black) {
                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    UriImage(
                        uri = uri,
                        maxSize = 1600,
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                        contentScale = ContentScale.Fit,
                    )
                    TextButton(onClick = { previewImage = null }) {
                        Text("关闭", fontSize = 13.sp, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryPane(
    state: ImportUiState,
    onPickFile: () -> Unit,
    onPaste: () -> Unit,
    onLooseChange: (Boolean) -> Unit,
    onTextChange: (String) -> Unit,
    onTakePhoto: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onAiEnhance: () -> Unit = {},
    aiConfigured: Boolean = false,
    aiSummary: String = "",
    onOpenAiSettings: () -> Unit = {},
    onPreviewImage: (Uri) -> Unit = {},
) {
    var showRaw by remember { mutableStateOf(false) }
    Column {
        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("导入入口", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    if (state.fileName != null) {
                        Text(state.fileName, fontSize = 10.sp, color = Teal)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onPickFile,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        modifier = Modifier.weight(1f).testTag("pick_file"),
                    ) { Text("选择文件", fontSize = 13.sp) }
                    Button(
                        onClick = onPaste,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.weight(1f).testTag("paste_text"),
                    ) { Text("粘贴文字", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
                // N1：图片转待办（本地离线 OCR）
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onTakePhoto,
                        enabled = !state.ocrLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Teal.copy(alpha = 0.12f),
                            contentColor = Teal,
                        ),
                        modifier = Modifier.weight(1f).testTag("ocr_camera"),
                    ) { Text("拍照识别", fontSize = 13.sp) }
                    Button(
                        onClick = onPickPhoto,
                        enabled = !state.ocrLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Teal.copy(alpha = 0.12f),
                            contentColor = Teal,
                        ),
                        modifier = Modifier.weight(1f).testTag("ocr_gallery"),
                    ) { Text("相册识别", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "本地离线 OCR（中文），照片不出本机；识别后按宽松模式自动断句，可对照原图修改原文",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.rawText.isNotBlank() || state.aiLoading || state.aiEnhanced) {
                    Spacer(Modifier.height(10.dp))
                    if (aiConfigured) {
                        Button(
                            onClick = onAiEnhance,
                            enabled = !state.aiLoading,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth().testTag("ai_enhance"),
                        ) {
                            Text(
                                when {
                                    state.aiLoading -> "外部 AI 整理中…"
                                    state.aiEnhanced -> "✓ 已用 AI 整理 · 点此重新整理"
                                    else -> "用外部 AI 整理成规范 6 列"
                                },
                                fontSize = 13.sp,
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "已配置：$aiSummary · 表格/标题/断句乱时优先用 AI，效果更准",
                            fontSize = 10.sp,
                            color = Teal,
                        )
                    } else {
                        OutlinedButton(
                            onClick = onOpenAiSettings,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("ai_enhance"),
                        ) {
                            Text("配置外部 AI（让整理更准）", fontSize = 12.sp, color = Teal)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "未配置外部 AI：本地 OCR 适合简单清单，表格/标题较多时建议配置",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!state.aiNotice.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.aiNotice,
                            fontSize = 10.sp,
                            color = if (state.aiEnhanced) Teal else Coral,
                            modifier = Modifier.testTag("ai_notice"),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = state.looseMode, onCheckedChange = onLooseChange)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("宽松模式", fontSize = 12.sp)
                        Text(
                            if (state.effectiveLoose) "整行作任务名，自动提取日期/时间" else "严格按 6 列规范解析",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.loading) {
                    Spacer(Modifier.height(8.dp))
                    Text("正在读取文件…", fontSize = 11.sp, color = Teal, modifier = Modifier.testTag("import_loading"))
                }
                if (state.ocrLoading) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "正在本地识别 ${state.ocrImageCount} 张图片…",
                        fontSize = 11.sp,
                        color = Teal,
                        modifier = Modifier.testTag("ocr_loading"),
                    )
                }
                if (state.fileError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        state.fileError,
                        fontSize = 11.sp,
                        color = Coral,
                        modifier = Modifier.testTag("import_error"),
                    )
                }
                // V2.2：展示已导入的图片，点击可看原图，方便和识别结果逐条对照
                if (state.ocrImages.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "已导入 ${state.ocrImages.size} 张图片（点击看原图对照）",
                        fontSize = 10.sp,
                        color = Teal,
                        modifier = Modifier.testTag("ocr_images_label"),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.ocrImages.forEachIndexed { index, uri ->
                            UriImage(
                                uri = uri,
                                maxSize = 320,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onPreviewImage(uri) }
                                    .testTag("ocr_image_$index"),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("预览（标准化 6 列）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                if (state.rows.isEmpty()) {
                    Text(
                        if (state.rawText.isEmpty()) "在此粘贴，或先选择文件…" else "未解析出有效行，请检查格式",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 10.dp).testTag("import_preview"),
                    )
                } else {
                    Column(Modifier.horizontalScroll(rememberScrollState())) {
                        PreviewHeaderRow()
                        state.rows.take(PREVIEW_LIMIT).forEach { PreviewRow(it) }
                    }
                    if (state.rows.size > PREVIEW_LIMIT) {
                        Text(
                            "共 ${state.rows.size} 项，完整核对见下方草稿表",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                if (state.rawText.isNotEmpty()) {
                    val lines = remember(state.rawText) { state.rawText.trim().lines().size }
                    TextButton(
                        onClick = { showRaw = !showRaw },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("toggle_raw_text"),
                    ) {
                        Text(
                            if (showRaw) {
                                "收起原始文本（$lines 行）"
                            } else if (state.ocrImages.isNotEmpty()) {
                                "查看/编辑识别原文（$lines 行）"
                            } else {
                                "查看原始文本（$lines 行）"
                            },
                            fontSize = 11.sp,
                            color = Teal,
                        )
                    }
                    if (showRaw) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp, max = 200.dp)
                                .background(MaterialTheme.colorScheme.background, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            BasicTextField(
                                value = state.rawText,
                                onValueChange = onTextChange,
                                modifier = Modifier.fillMaxWidth().testTag("raw_text_field"),
                                textStyle = TextStyle(
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(Teal),
                            )
                        }
                    }
                }
                if (state.warnings.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    state.warnings.take(4).forEach { warning ->
                        Text("· $warning", fontSize = 10.sp, color = Coral)
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftPane(
    state: ImportUiState,
    onToggleRow: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onEditTitle: (Int, String) -> Unit,
    onEditDate: (Int, String) -> Unit,
    onEditTime: (Int, String) -> Unit,
    onEditNote: (Int, String) -> Unit,
    onEditPriority: (Int, Priority) -> Unit,
    onEditRepeat: (Int, RepeatType) -> Unit,
    onCommit: () -> Unit,
) {
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("草稿核对", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(
                    "合法 ${state.rows.size - state.invalidCount} · 非法 ${state.invalidCount}",
                    fontSize = 10.sp,
                    color = if (state.invalidCount > 0) WeekendRed else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onToggleAll(true) }) { Text("全选", fontSize = 11.sp, color = Teal) }
                TextButton(onClick = { onToggleAll(false) }) { Text("全不选", fontSize = 11.sp, color = Teal) }
            }
            Spacer(Modifier.height(4.dp))
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                HeaderRow()
                state.rows.forEach { row ->
                    DraftRowView(
                        row = row,
                        onToggle = { onToggleRow(row.key) },
                        onEditTitle = { onEditTitle(row.key, it) },
                        onEditDate = { onEditDate(row.key, it) },
                        onEditTime = { onEditTime(row.key, it) },
                        onEditNote = { onEditNote(row.key, it) },
                        onEditPriority = { onEditPriority(row.key, it) },
                        onEditRepeat = { onEditRepeat(row.key, it) },
                    )
                }
                if (state.rows.isEmpty()) {
                    Text(
                        "解析结果会显示在这里",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onCommit,
                enabled = state.selectedCount > 0,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("commit_import"),
            ) {
                Text("批量入库（${state.selectedCount} 项）", fontSize = 14.sp)
            }
            if (state.committedCount != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    buildString {
                        append("已入库 ${state.committedCount} 项，提醒已注册")
                        if (state.committedUnscheduled > 0) {
                            append("；其中 ${state.committedUnscheduled} 项无日期，已放入今日页「待安排」")
                        }
                    },
                    fontSize = 11.sp,
                    color = Teal,
                )
            }
        }
    }
}

private val COL_CHECK = 44.dp
private val COL_TITLE = 170.dp
private val COL_DATE = 110.dp
private val COL_TIME = 78.dp
private val COL_PRIORITY = 64.dp
private val COL_REPEAT = 76.dp
private val COL_NOTE = 150.dp

/** 预览最多显示的标准化行数，其余引导到草稿表查看。 */
private const val PREVIEW_LIMIT = 4

@Composable
private fun PreviewHeaderRow() {
    Row(
        Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "任务" to COL_TITLE,
            "日期" to COL_DATE,
            "时间" to COL_TIME,
            "优先级" to COL_PRIORITY,
            "重复" to COL_REPEAT,
            "备注" to COL_NOTE,
        ).forEach { (text, width) ->
            Text(
                text = text,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(width).padding(horizontal = 4.dp),
            )
        }
    }
}

/** 标准化只读预览行：与草稿表列顺序一致，解析结果先规范化再展示。 */
@Composable
private fun PreviewRow(row: DraftRow) {
    Row(
        Modifier
            .background(
                if (row.valid) Color.Transparent else WeekendRed.copy(alpha = 0.08f),
                RoundedCornerShape(8.dp),
            )
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewCell(row.title.ifBlank { "（缺任务名）" }, COL_TITLE, if (row.valid) null else WeekendRed)
        PreviewCell(row.date.orEmpty().ifBlank { "无日期" }, COL_DATE, null)
        PreviewCell(row.time.orEmpty().ifBlank { "全天" }, COL_TIME, null)
        PreviewCell(
            text = priorityLabel(row.priority),
            width = COL_PRIORITY,
            color = when (row.priority) {
                Priority.HIGH -> Coral
                Priority.MEDIUM -> Teal
                Priority.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        PreviewCell(repeatLabel(row.repeatType), COL_REPEAT, Teal)
        PreviewCell(row.note.orEmpty(), COL_NOTE, null)
    }
}

@Composable
private fun PreviewCell(text: String, width: androidx.compose.ui.unit.Dp, color: Color?) {
    Text(
        text = text,
        fontSize = 11.sp,
        maxLines = 1,
        color = color ?: MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(width).padding(horizontal = 4.dp),
    )
}

private fun priorityLabel(priority: Priority): String = when (priority) {
    Priority.HIGH -> "高"
    Priority.MEDIUM -> "中"
    Priority.LOW -> "低"
}

private fun repeatLabel(repeat: RepeatType): String = when (repeat) {
    RepeatType.NONE -> "不重复"
    RepeatType.DAILY -> "每天"
    RepeatType.WEEKLY -> "每周"
    RepeatType.MONTHLY -> "每月"
    RepeatType.CUSTOM -> "自定义"
}

@Composable
private fun HeaderRow() {
    Row(
        Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "" to COL_CHECK,
            "任务" to COL_TITLE,
            "日期" to COL_DATE,
            "时间" to COL_TIME,
            "优先级" to COL_PRIORITY,
            "重复" to COL_REPEAT,
            "备注" to COL_NOTE,
        ).forEach { (text, width) ->
            Text(
                text = text,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(width).padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun DraftRowView(
    row: DraftRow,
    onToggle: () -> Unit,
    onEditTitle: (String) -> Unit,
    onEditDate: (String) -> Unit,
    onEditTime: (String) -> Unit,
    onEditNote: (String) -> Unit,
    onEditPriority: (Priority) -> Unit,
    onEditRepeat: (RepeatType) -> Unit,
) {
    val rowBg = if (row.valid) Color.Transparent else WeekendRed.copy(alpha = 0.08f)
    Column {
        Row(
            Modifier
                .background(rowBg, RoundedCornerShape(8.dp))
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(COL_CHECK), contentAlignment = Alignment.Center) {
                Checkbox(
                    checked = row.selected,
                    onCheckedChange = { onToggle() },
                    enabled = row.valid,
                    colors = CheckboxDefaults.colors(checkedColor = Teal),
                )
            }
            Cell(row.title, COL_TITLE, onEditTitle, "任务名")
            Cell(row.date.orEmpty(), COL_DATE, onEditDate, "YYYY-MM-DD")
            Cell(row.time.orEmpty(), COL_TIME, onEditTime, "HH:MM")
            Box(Modifier.width(COL_PRIORITY), contentAlignment = Alignment.Center) {
                Text(
                    text = when (row.priority) {
                        Priority.HIGH -> "高"
                        Priority.MEDIUM -> "中"
                        Priority.LOW -> "低"
                    },
                    fontSize = 11.sp,
                    color = when (row.priority) {
                        Priority.HIGH -> Coral
                        Priority.MEDIUM -> Teal
                        Priority.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clickable {
                            onEditPriority(
                                when (row.priority) {
                                    Priority.HIGH -> Priority.LOW
                                    Priority.MEDIUM -> Priority.HIGH
                                    Priority.LOW -> Priority.MEDIUM
                                }
                            )
                        }
                        .padding(4.dp),
                )
            }
            Box(Modifier.width(COL_REPEAT), contentAlignment = Alignment.Center) {
                Text(
                    text = when (row.repeatType) {
                        RepeatType.NONE -> "不重复"
                        RepeatType.DAILY -> "每天"
                        RepeatType.WEEKLY -> "每周"
                        RepeatType.MONTHLY -> "每月"
                        RepeatType.CUSTOM -> "自定义"
                    },
                    fontSize = 10.sp,
                    color = Teal,
                    modifier = Modifier
                        .clickable {
                            onEditRepeat(
                                when (row.repeatType) {
                                    RepeatType.NONE -> RepeatType.DAILY
                                    RepeatType.DAILY -> RepeatType.WEEKLY
                                    RepeatType.WEEKLY -> RepeatType.MONTHLY
                                    RepeatType.MONTHLY -> RepeatType.NONE
                                    RepeatType.CUSTOM -> RepeatType.NONE
                                }
                            )
                        }
                        .padding(4.dp),
                )
            }
            Cell(row.note.orEmpty(), COL_NOTE, onEditNote, "备注")
        }
        if (!row.valid || row.errors.isNotEmpty()) {
            Text(
                text = row.errors.joinToString("；").ifEmpty { "任务名不能为空" },
                fontSize = 9.sp,
                color = WeekendRed,
                modifier = Modifier.padding(start = COL_CHECK + 6.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun Cell(value: String, width: androidx.compose.ui.unit.Dp, onChange: (String) -> Unit, hint: String) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(Teal),
        modifier = Modifier
            .width(width)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                if (value.isEmpty()) {
                    Text(hint, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
                inner()
            }
        },
    )
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "导入文件"
}

/** V2.2：按需缩略解码本地/相册图片，避免大图 OOM。 */
@Composable
private fun UriImage(
    uri: Uri,
    maxSize: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri, maxSize) {
        value = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, maxSize) }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = "已导入图片",
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Text("…", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxSize: Int): ImageBitmap? = runCatching {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val width = info.size.width
        val height = info.size.height
        val longest = maxOf(width, height, 1)
        if (longest > maxSize) {
            val scale = maxSize.toFloat() / longest
            decoder.setTargetSize(
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1),
            )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    bitmap.asImageBitmap()
}.getOrNull()

/** N1：给系统相机准备一个可写的缓存文件 Uri（FileProvider）。 */
private fun createCameraUri(context: Context): Uri {
    val dir = java.io.File(context.cacheDir, "ocr").apply { mkdirs() }
    val file = java.io.File(dir, "ocr_${System.currentTimeMillis()}.jpg")
    return androidx.core.content.FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )
}
