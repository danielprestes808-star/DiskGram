package com.drdisagree.diskgram.presentation.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drdisagree.diskgram.domain.model.DriveFolder
import com.drdisagree.diskgram.resources.Res
import com.drdisagree.diskgram.resources.common_content_description_available_offline
import com.drdisagree.diskgram.resources.common_content_description_favorite
import com.drdisagree.diskgram.resources.common_content_description_selected
import com.drdisagree.diskgram.resources.common_select
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridItem(
    folder: DriveFolder,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean = selected
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .semantics { if (selected) this.selected = true }
            .combinedClickable(
                onLongClickLabel = stringResource(Res.string.common_select),
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.55f),
            contentAlignment = Alignment.Center
        ) {
            AuroraFolder(Modifier.size(44.dp))
            if (!folder.isHidden && !folder.isArchived) {
                com.drdisagree.diskgram.presentation.gallery.FolderCover(folder.id)
            }
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(Res.string.common_content_description_selected),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (folder.isFavorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = stringResource(Res.string.common_content_description_favorite),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (folder.isAvailableOffline) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.OfflinePin,
                        contentDescription = stringResource(
                            Res.string.common_content_description_available_offline
                        ),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            Text(
                text = folder.contentsLabel(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun AuroraFolder(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.minDimension / 24f
        val radius = androidx.compose.ui.geometry.CornerRadius(2*u)
        drawRoundRect(colors.secondary, androidx.compose.ui.geometry.Offset(u, 3*u),
            androidx.compose.ui.geometry.Size(10*u, 9*u), radius)
        drawRoundRect(colors.secondary, androidx.compose.ui.geometry.Offset(u, 5*u),
            androidx.compose.ui.geometry.Size(22*u, 15*u), radius)
        drawRoundRect(colors.surface, androidx.compose.ui.geometry.Offset(3*u, 7*u),
            androidx.compose.ui.geometry.Size(18*u, 9*u), radius)
        drawRoundRect(androidx.compose.ui.graphics.Brush.linearGradient(listOf(colors.primary, colors.tertiary)),
            androidx.compose.ui.geometry.Offset(u, 9*u), androidx.compose.ui.geometry.Size(22*u, 12*u), radius)
    }
}
