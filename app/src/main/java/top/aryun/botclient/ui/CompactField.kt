package top.aryun.botclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import top.aryun.botclient.ui.theme.Tokens

/**
 * 紧凑输入框。
 *
 * 不用 OutlinedTextField 的原因：M3 的输入框有 56dp 最小高度 + 16dp 内边距 + 一圈描边，
 * 三个（两个搜索 + 消息输入）堆在页面上很笨重。这里自己用 BasicTextField 拼一个
 * 「圆角胶囊 + 灰底 + 无描边」的现代样式，高度压在 40dp 左右。
 */
@Composable
fun CompactField(
    field: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    BasicTextField(
        value = field,
        onValueChange = onValueChange,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp, max = if (singleLine) 40.dp else 132.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = Tokens.Space.M, vertical = if (singleLine) 0.dp else 10.dp),
                // 一律垂直居中：多行时 Box 高度随内容走，居中在视觉上等于贴顶，不会出现「字偏上」。
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (field.text.isEmpty()) {
                        Text(
                            placeholder,
                            // 提示字要和正文字号一致，否则看起来像没对齐。
                            style = if (singleLine) {
                                MaterialTheme.typography.bodySmall
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/**
 * 纯字符串版本（搜索框、弹窗输入用）。
 *
 * 这里**必须自己持有 TextFieldValue**：如果每次重组都新建一个 `TextFieldValue(value)`，
 * 它的 selection 永远是 0，光标会被拉回最前面，表现就是「只能在内首字前插字、像编辑不了」。
 */
@Composable
fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // 外部改了值（比如还原草稿、清空搜索）才同步，别覆盖用户正在编辑的光标。
    LaunchedEffect(value) {
        if (field.text != value) {
            field = TextFieldValue(value, TextRange(value.length))
        }
    }
    CompactField(
        field = field,
        onValueChange = { updated ->
            field = updated
            onValueChange(updated.text)
        },
        placeholder = placeholder,
        modifier = modifier,
        keyboardOptions = keyboardOptions,
    )
}
