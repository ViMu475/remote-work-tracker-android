package com.remotework.tracker.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** Public facts shown in "About the app". The author is the pseudonym only; the contact is the public support address. */
internal object AboutInfo {
    const val APP_NAME = "Remote Work Tracker"
    const val AUTHOR = "ViMu475"
    const val PROJECT_URL = "https://github.com/ViMu475"
    const val PRIVACY_URL = "https://github.com/ViMu475/remote-work-tracker-android/blob/main/PRIVACY.md"
    const val CONTACT = "IllyriaSupport@gmail.com"
    const val LICENSE = "MIT"
}

/** The text lines of the about dialog in their order (pure, unit-tested). */
internal fun aboutLines(lang: String, version: String): List<String> = listOf(
    AboutInfo.APP_NAME,
    t("about_version", lang).format(version),
    t("about_author", lang).format(AboutInfo.AUTHOR),
    t("about_license", lang).format(AboutInfo.LICENSE),
    "${t("about_contact", lang)}: ${AboutInfo.CONTACT}"
)

/** The share intent: plain text with the project link (opens the system chooser). */
internal fun aboutShareIntent(lang: String): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, AboutInfo.APP_NAME)
    putExtra(Intent.EXTRA_TEXT, "${AboutInfo.APP_NAME} – ${t("about_project", lang)}: ${AboutInfo.PROJECT_URL}")
}

/** Opens a link in the browser (no INTERNET permission needed: the browser loads it). False without a browser. */
internal fun openLink(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit, tag: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp).testTag(tag)
    )
}

/** "About the app": name, version, author (pseudonym), project link with QR code and share, licence, privacy, contact. */
@Composable
fun AboutDialog(lang: String, version: String, onMessage: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lines = aboutLines(lang, version)
    fun open(url: String) { if (!openLink(context, url)) onMessage(t("about_open_error", lang)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("about_dialog"),
        title = { Text(t("about", lang)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(lines[0], style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(lines[1], style = MaterialTheme.typography.bodyMedium)
                Text(lines[2], style = MaterialTheme.typography.bodyMedium)
                Text(t("about_project", lang), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                LinkText(AboutInfo.PROJECT_URL.removePrefix("https://"), { open(AboutInfo.PROJECT_URL) }, "about_project_link")
                Image(
                    painter = painterResource(R.drawable.qr_github),
                    contentDescription = t("about_qr", lang),
                    modifier = Modifier.size(180.dp).align(Alignment.CenterHorizontally).testTag("about_qr")
                )
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(Intent.createChooser(aboutShareIntent(lang), t("about_share", lang)))
                        } catch (e: ActivityNotFoundException) {
                            onMessage(t("about_open_error", lang))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("about_share")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(t("about_share", lang))
                }
                Text(lines[3], style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                LinkText(t("about_privacy", lang), { open(AboutInfo.PRIVACY_URL) }, "about_privacy_link")
                Text(lines[4], style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("close", lang)) } }
    )
}
