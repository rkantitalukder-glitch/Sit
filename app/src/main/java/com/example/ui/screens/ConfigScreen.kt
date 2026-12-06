package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppSettings
import com.example.data.model.GmailMode
import com.example.ui.theme.CardBorder
import com.example.ui.theme.CardSurface
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.InnerSurface
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.SkyBlueAccent
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ConfigScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedBorderColor = EmeraldPrimary,
        unfocusedBorderColor = SubtleBorder,
        focusedLabelColor = EmeraldPrimary,
        unfocusedLabelColor = TextSecondary
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightBg)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Gmail-First Strategy Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = CardSurface,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AlternateEmail,
                        contentDescription = null,
                        tint = SkyBlueAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Initial Gmail Source (Before OTP Edit)",
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Meta signup opens with Gmail first. Once Meta asks for OTP, the engine clicks 'Edit number or email' and replaces it with TempMail Plus before entering Muse AI.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                GmailMode.entries.forEach { mode ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onUpdateSettings { it.copy(gmailMode = mode) } },
                        shape = RoundedCornerShape(10.dp),
                        color = InnerSurface,
                        border = BorderStroke(
                            1.dp,
                            if (settings.gmailMode == mode) EmeraldPrimary else SubtleBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.gmailMode == mode,
                                onClick = { onUpdateSettings { it.copy(gmailMode = mode) } },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = EmeraldPrimary,
                                    unselectedColor = TextSecondary
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = mode.subtitle,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }

                if (settings.gmailMode == GmailMode.DOT_TRICK) {
                    OutlinedTextField(
                        value = settings.baseGmail,
                        onValueChange = { valStr -> onUpdateSettings { it.copy(baseGmail = valStr) } },
                        label = { Text("Base Gmail (e.g. yourname@gmail.com)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (settings.gmailMode == GmailMode.CUSTOM_POOL) {
                    OutlinedTextField(
                        value = settings.customGmailPool,
                        onValueChange = { valStr -> onUpdateSettings { it.copy(customGmailPool = valStr) } },
                        label = { Text("Gmail Pool (one email per line)") },
                        minLines = 3,
                        maxLines = 6,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Engine & Browser Options Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = CardSurface,
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Browser & Runner Options",
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                ToggleOptionRow(
                    title = "Auto-Loop Cycles",
                    subtitle = "Automatically wipe session and start next account after cooldown",
                    checked = settings.autoLoop,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoLoop = checked) } }
                )

                ToggleOptionRow(
                    title = "Desktop User-Agent",
                    subtitle = "Emulate desktop Chrome UA inside WebView (for full-width Meta forms)",
                    checked = settings.desktopUserAgent,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(desktopUserAgent = checked) } }
                )

                ToggleOptionRow(
                    title = "Block Heavy Video/Audio Media",
                    subtitle = "Speeds up Meta & Muse AI page loads on mobile connections",
                    checked = settings.blockMedia,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(blockMedia = checked) } }
                )
            }
        }
    }
}

@Composable
private fun ToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = InnerSurface,
        border = BorderStroke(1.dp, SubtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MidnightBg,
                    checkedTrackColor = EmeraldPrimary,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = CardSurface
                )
            )
        }
    }
}
