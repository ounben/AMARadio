package com.ounben.amaradio.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.format.DateUtils
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.ui.AMARadioTheme
import java.text.DateFormat

class TrackHistoryInfoDialog(private val historyEntry: TrackHistoryEntry) : BottomSheetDialogFragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return ComposeView(requireContext()).apply {
            setContent {
                AMARadioTheme {
                    TrackInfoContent(
                        entry = historyEntry,
                        onCopy = { copyToClipboard() }
                    )
                }
            }
        }
    }

    @Composable
    private fun TrackInfoContent(entry: TrackHistoryEntry, onCopy: () -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.size(120.dp),
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 4.dp
            ) {
                AsyncImage(
                    model = entry.artUrl,
                    contentDescription = null,
                    error = painterResource(R.drawable.ic_radio_24dp),
                    placeholder = painterResource(R.drawable.ic_radio_24dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = entry.track,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = entry.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            val dateStr = try {
                DateFormat.getDateInstance().format(entry.startTime)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format track start date", t)
                ""
            }
            val durationStr = try {
                if (entry.endTime.after(entry.startTime)) {
                    val elapsed = (entry.endTime.time - entry.startTime.time) / 1000
                    " • ${DateUtils.formatElapsedTime(elapsed)}"
                } else {
                    ""
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to format track duration", t)
                ""
            }

            Text(
                text = "$dateStr$durationStr",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = stringResource(R.string.action_copy_info))
            }
        }
    }

    private fun copyToClipboard() {
        try {
            val context = context ?: return
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                val info = "${historyEntry.artist} - ${historyEntry.track}"
                val clip = ClipData.newPlainText("Track info", info)
                clipboard.setPrimaryClip(clip)
                Utils.showToast(context, R.string.notify_track_info_copied)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to copy track info to clipboard", t)
        } finally {
            try {
                dismissAllowingStateLoss()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to dismiss TrackHistoryInfoDialog", t)
            }
        }
    }

    companion object {
        private const val TAG = "TrackHistoryInfoDialog"
        const val FRAGMENT_TAG = "tracks_history_info_dialog_fragment"
    }
}
