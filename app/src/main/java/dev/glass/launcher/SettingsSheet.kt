package dev.glass.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Text = Color.White
private val Muted = Color.White.copy(alpha = 0.62f)
private val Accent = Color(0xFF4C8DFF)

/** Glass bottom sheet with every setting. Changes apply live and are saved immediately. */
@Composable
fun SettingsSheet(
    settings: LauncherSettings,
    autoRows: Int,
    hiddenApps: List<AppEntry>,
    onChange: (LauncherSettings) -> Unit,
    onUnhide: (AppEntry) -> Unit,
    onPickWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit,
    onAddWidget: () -> Unit,
    /** Hides every app on the home pages (not the dock); asks first. */
    onHideAll: () -> Unit,
    /** Apps on the home pages now, for the button; 0 disables it. */
    shownApps: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showHidden by remember { mutableStateOf(false) }
    Glass(
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        modifier = modifier,
        tint = Color(0xFF0B1226).copy(alpha = 0.55f),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showHidden) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Quay lại") { showHidden = false },
                        contentAlignment = Alignment.Center,
                    ) { StrokeIcon(Glyph.BACK, 22.dp) }
                } else {
                    Spacer(Modifier.width(10.dp))
                }
                BasicText(
                    if (showHidden) "App đã ẩn" else "Tùy chỉnh",
                    modifier = Modifier.weight(1f),
                    style = TextStyle(Text, 22.sp, FontWeight.SemiBold),
                )
                Pill("Xong", onClose)
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 28.dp),
            ) {
                if (showHidden) {
                    HiddenApps(hiddenApps, onUnhide)
                    return@Column
                }
                Section("Bố cục")
                Stepper("Số cột app", settings.columns.toString(), LauncherSettings.COLUMNS, settings.columns) {
                    onChange(settings.copy(columns = it))
                }
                Stepper(
                    "Số hàng app",
                    if (settings.rows == 0) "Tự động ($autoRows)" else settings.rows.toString(),
                    // One step below the real range stands for "auto".
                    (LauncherSettings.ROWS.first - 1)..LauncherSettings.ROWS.last,
                    if (settings.rows == 0) LauncherSettings.ROWS.first - 1 else settings.rows,
                ) { onChange(settings.copy(rows = if (it < LauncherSettings.ROWS.first) 0 else it)) }
                Stepper("Cỡ icon", "${settings.iconSize} dp", LauncherSettings.ICON_SIZE, settings.iconSize, step = 4) {
                    onChange(settings.copy(iconSize = it))
                }
                Toggle("Hiện tên app", settings.showLabels) { onChange(settings.copy(showLabels = it)) }

                Section("Widget")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button, onClick = onAddWidget),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText("Thêm widget", modifier = Modifier.weight(1f), style = TextStyle(Text, 16.sp))
                    StrokeIcon(Glyph.CHEVRON, 18.dp, Muted, 2f)
                }
                BasicText(
                    "Để xóa widget: nhấn giữ màn hình chính rồi bấm nút − trên widget.",
                    modifier = Modifier.padding(bottom = 4.dp),
                    style = TextStyle(Muted, 13.sp),
                )

                Section("Dock")
                Toggle("Hiện dock", settings.dock) { onChange(settings.copy(dock = it)) }

                Section("App")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { showHidden = true },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText("App đã ẩn", modifier = Modifier.weight(1f), style = TextStyle(Text, 16.sp))
                    BasicText(
                        if (hiddenApps.isEmpty()) "Không có" else "${hiddenApps.size} app",
                        style = TextStyle(Muted, 15.sp),
                    )
                    StrokeIcon(Glyph.CHEVRON, 18.dp, Muted, 2f)
                }

                Pill(
                    if (shownApps > 0) "Ẩn tất cả app khỏi màn hình chính" else "Màn hình chính không còn app",
                    { if (shownApps > 0) onHideAll() },
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                BasicText(
                    "Màn hình chính chỉ còn widget và dock. Sau đó kéo app từ Thư viện ứng dụng hoặc Tìm kiếm ra để đặt lại từng app.",
                    modifier = Modifier.padding(top = 8.dp),
                    style = TextStyle(Muted, 13.sp),
                )

                Section("Kính & hình nền")
                Stepper("Độ mờ kính", "${settings.blur}", LauncherSettings.BLUR, settings.blur, step = 4) {
                    onChange(settings.copy(blur = it))
                }
                Stepper("Độ đục kính", "${settings.glassOpacity}%", LauncherSettings.GLASS_OPACITY, settings.glassOpacity, step = 3) {
                    onChange(settings.copy(glassOpacity = it))
                }
                Stepper("Làm tối hình nền", "${settings.dim}%", LauncherSettings.DIM, settings.dim, step = 4) {
                    onChange(settings.copy(dim = it))
                }
                Stepper(
                    "Làm mờ hình nền",
                    if (settings.wallBlur == 0) "Tắt" else "${settings.wallBlur}",
                    LauncherSettings.WALL_BLUR,
                    settings.wallBlur,
                    step = 4,
                ) {
                    onChange(settings.copy(wallBlur = it))
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Đổi hình nền", onPickWallpaper, Modifier.weight(1f))
                    Pill("Hình nền mặc định", onResetWallpaper, Modifier.weight(1f))
                }
                BasicText(
                    "Hình nền cũng được đặt cho màn hình chính và màn khóa của hệ thống.",
                    modifier = Modifier.padding(top = 8.dp),
                    style = TextStyle(Muted, 13.sp),
                )

                Section("Cử chỉ")
                BasicText("Vuốt xuống trên màn hình chính", modifier = Modifier.padding(vertical = 8.dp), style = TextStyle(Text, 16.sp))
                Choice(
                    options = listOf(SwipeDown.SEARCH to "Tìm kiếm", SwipeDown.NOTIFICATIONS to "Thông báo"),
                    selected = settings.swipeDown,
                ) { onChange(settings.copy(swipeDown = it)) }

                Section("Hiệu ứng")
                Toggle("Hiệu ứng sau khi mở khóa", settings.entrance) { onChange(settings.copy(entrance = it)) }
                Toggle("Hình nền nghiêng theo máy", settings.parallax) { onChange(settings.copy(parallax = it)) }

                Spacer(Modifier.height(18.dp))
                Pill("Đặt lại mặc định", { onChange(LauncherSettings()) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun HiddenApps(apps: List<AppEntry>, onUnhide: (AppEntry) -> Unit) {
    if (apps.isEmpty()) {
        BasicText(
            "Chưa ẩn app nào. Nhấn giữ một app, bấm − rồi chọn Xóa khỏi màn hình chính để ẩn.",
            modifier = Modifier.padding(top = 16.dp),
            style = TextStyle(Muted, 15.sp, lineHeight = 21.sp),
        )
        return
    }
    apps.forEach { app ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(app.icon, contentDescription = null, modifier = Modifier.size(40.dp))
            BasicText(app.label, modifier = Modifier.weight(1f), style = TextStyle(Text, 16.sp))
            Pill("Hiện lại", { onUnhide(app) })
        }
    }
}

@Composable
private fun Section(title: String) {
    BasicText(
        title.uppercase(),
        modifier = Modifier.padding(top = 22.dp, bottom = 6.dp),
        style = TextStyle(Muted, 12.sp, FontWeight.SemiBold, letterSpacing = 0.8.sp),
    )
}

@Composable
private fun Stepper(
    label: String,
    value: String,
    range: IntRange,
    current: Int,
    step: Int = 1,
    onValue: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, modifier = Modifier.weight(1f), style = TextStyle(Text, 16.sp))
        RoundButton("−", "Giảm $label", enabled = current > range.first) {
            onValue((current - step).coerceAtLeast(range.first))
        }
        BasicText(
            value,
            modifier = Modifier.width(100.dp),
            style = TextStyle(Text, 15.sp, FontWeight.Medium, textAlign = TextAlign.Center),
        )
        RoundButton("+", "Tăng $label", enabled = current < range.last) {
            onValue((current + step).coerceAtMost(range.last))
        }
    }
}

@Composable
private fun RoundButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.16f else 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(symbol, style = TextStyle(Text.copy(alpha = if (enabled) 1f else 0.35f), 20.sp, FontWeight.Medium))
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onValue: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = value, role = Role.Switch, onValueChange = onValue),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, modifier = Modifier.weight(1f), style = TextStyle(Text, 16.sp))
        Box(
            Modifier
                .size(width = 52.dp, height = 32.dp)
                .clip(CircleShape)
                .background(if (value) Accent else Color.White.copy(alpha = 0.18f))
                .padding(3.dp),
        ) {
            Box(
                Modifier
                    .offset(x = if (value) 20.dp else 0.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(label, style = TextStyle(Text, 14.sp, if (on) FontWeight.SemiBold else FontWeight.Normal))
            }
        }
    }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = TextStyle(Text, 15.sp, FontWeight.Medium))
    }
}
