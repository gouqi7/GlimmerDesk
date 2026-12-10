package app.screenclock.ui.desk

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.screenclock.R
import app.screenclock.domain.desk.CuratedWallpaper
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.OnlineWallpaperCatalog
import app.screenclock.ui.LocalUiPalette

internal data class WallpaperHubStatus(
    val busy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

/**
 * Dialog opened from the desk editor to pick curated Public Domain online wallpapers,
 * import an HTTPS image/MP4 URL, or pick a local image/video from the device.
 */
@Composable
internal fun WallpaperHubDialog(
    desk: DeskConfig,
    status: WallpaperHubStatus,
    onPickCurated: (CuratedWallpaper) -> Unit,
    onImportUrl: (String) -> Unit,
    onImportLocal: (Uri) -> Unit,
    onToggleMotion: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalUiPalette.current
    var urlInput by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportLocal(uri)
    }

    AlertDialog(
        onDismissRequest = { if (!status.busy) onDismiss() },
        containerColor = palette.tile,
        titleContentColor = palette.on,
        textContentColor = palette.on2,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.wallpaper_hub_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.on,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.wallpaper_hub_subtitle),
                    fontSize = 12.sp,
                    color = palette.on3,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (status.busy) {
                    Text(
                        text = stringResource(R.string.wallpaper_hub_downloading),
                        color = palette.accent,
                        fontSize = 13.sp,
                    )
                } else if (!status.message.isNullOrBlank()) {
                    Text(
                        text = status.message,
                        color = if (status.isError) palette.alert else palette.accent,
                        fontSize = 13.sp,
                    )
                }

                Text(
                    text = stringResource(R.string.wallpaper_hub_curated_section),
                    color = palette.on,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                OnlineWallpaperCatalog.items.forEach { item ->
                    val selected = desk.background == DeskBackgroundId.OnlineWallpaper &&
                        desk.onlineWallpaperId == item.id
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(
                                if (selected) palette.accentSoft.copy(alpha = 0.25f) else palette.field,
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) palette.accent else palette.tileBorder,
                                shape = shape,
                            )
                            .clickable(enabled = !status.busy) { onPickCurated(item) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(item.accentHex)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = palette.on,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.subtitle} · ${item.license.badge}",
                                color = palette.on3,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.wallpaper_hub_custom_section),
                    color = palette.on,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it.take(512) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        enabled = !status.busy,
                        textStyle = TextStyle(color = palette.on, fontSize = 13.sp),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.wallpaper_hub_url_hint),
                                color = palette.on3,
                                fontSize = 12.sp,
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.on,
                            unfocusedTextColor = palette.on,
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.outline.copy(alpha = 0.5f),
                            cursorColor = palette.accent,
                        ),
                    )
                    TextButton(
                        enabled = !status.busy && urlInput.isNotBlank(),
                        onClick = { onImportUrl(urlInput) },
                    ) {
                        Text(stringResource(R.string.wallpaper_hub_apply_url), color = palette.accent, fontSize = 13.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !status.busy,
                        onClick = { picker.launch(arrayOf("image/*", "video/mp4")) },
                    ) {
                        Text(stringResource(R.string.wallpaper_hub_pick_local), color = palette.accent, fontSize = 13.sp)
                    }
                    TextButton(
                        enabled = !status.busy,
                        onClick = onClearCache,
                    ) {
                        Text(stringResource(R.string.wallpaper_hub_clear_cache), color = palette.on3, fontSize = 12.5.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.wallpaper_hub_motion_title),
                            color = palette.on,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_hub_motion_desc),
                            color = palette.on3,
                            fontSize = 11.5.sp,
                        )
                    }
                    Switch(
                        checked = desk.wallpaperMotion,
                        onCheckedChange = onToggleMotion,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !status.busy, onClick = onDismiss) {
                Text(stringResource(R.string.desk_edit_done), color = palette.accent)
            }
        },
    )
}
