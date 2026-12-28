package com.todoforce.app.ui.quickadd

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.todoforce.app.domain.nlp.QuickAddParser
import com.todoforce.app.ui.theme.Teal

/**
 * N4：自然语言快速添加（一句话建待办）。
 * 输入即解析并在下方实时预览「标题 / 日期 / 时间 / 重复 / 提前量 / 优先级」，一键入库。
 */
@Composable
fun QuickAddDialog(
    onDismiss: () -> Unit,
    onCreate: (QuickAddParser.Result) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val parsed = remember(text) { QuickAddParser.parse(text) }
    val hasInput = text.isNotBlank()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().testTag("quick_add_dialog"),
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(18.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("取消", fontSize = 13.sp) }
                    Spacer(Modifier.weight(1f))
                    Text("一句话添加", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        if (parsed.title.isNotBlank()) onCreate(parsed)
                    }) { Text("添加", fontSize = 13.sp, color = Teal) }
                }
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("说一句话") },
                    placeholder = { Text("明天下午3点 交材料 提前10分钟") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().testTag("quick_add_input"),
                )
                Spacer(Modifier.height(8.dp))

                Text("试试这些说法", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "明天下午3点交材料",
                        "每周一三五 晨跑 提前10分钟",
                        "3天后 交房租 重要",
                        "每天8点吃药",
                        "明晚8点看电影",
                    ).forEach { example ->
                        Text(
                            text = example,
                            fontSize = 11.sp,
                            color = Teal,
                            modifier = Modifier
                                .background(Teal.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                .clickable { text = example }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (!hasInput) {
                    Text(
                        "支持：今天/明天/后天、周三/下周一、12月31日、下午3点/3点半/18:30、" +
                            "每天/每周一三五/每隔2天、提前10分钟、重要/不急",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("标题", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text(
                                parsed.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("quick_add_title"),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("日期", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text(parsed.date ?: "无", fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("时间", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text(parsed.time ?: "全天", fontSize = 12.sp)
                        }
                        if (parsed.repeatType != com.todoforce.app.data.model.RepeatType.NONE) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("重复", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    com.todoforce.app.domain.alarm.ReminderPlanner.describeRepeat(
                                        parsed.repeatType,
                                        com.todoforce.app.data.model.RepeatRuleCodec.decode(
                                            parsed.repeatType,
                                            parsed.repeatDetail,
                                        ),
                                    ),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        if (parsed.offsetMinutes > 0) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("提前提醒", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.weight(1f))
                                Text("${parsed.offsetMinutes} 分钟", fontSize = 12.sp)
                            }
                        }
                        if (parsed.priority != com.todoforce.app.data.model.Priority.MEDIUM) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("优先级", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (parsed.priority == com.todoforce.app.data.model.Priority.HIGH) "高" else "低",
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = { if (parsed.title.isNotBlank()) onCreate(parsed) },
                    enabled = hasInput,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("quick_add_confirm"),
                ) {
                    Text("添加待办", fontSize = 14.sp)
                }
            }
        }
    }
}
