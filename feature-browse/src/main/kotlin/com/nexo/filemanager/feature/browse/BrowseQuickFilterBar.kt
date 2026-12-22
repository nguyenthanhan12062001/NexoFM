package com.nexo.filemanager.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.designsystem.R

@Composable
internal fun BrowseQuickFilterBar(
    visible: Boolean,
    query: String,
    selectedCategory: FileCategory?,
    onQueryChange: (String) -> Unit,
    onCategorySelect: (FileCategory?) -> Unit,
    onClearFilter: () -> Unit,
    onSearchAllDevice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("browse_quick_filter_bar"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.browse_quick_filter_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty() || selectedCategory != null) {
                        IconButton(
                            onClick = onClearFilter,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("browse_quick_filter_clear"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.browse_quick_filter_clear),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browse_quick_filter_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val categoryOptions = listOf(
                    null to R.string.browse_quick_filter_all,
                    FileCategory.IMAGES to R.string.cat_images,
                    FileCategory.VIDEOS to R.string.cat_videos,
                    FileCategory.AUDIO to R.string.cat_audio,
                    FileCategory.DOCUMENTS to R.string.cat_documents,
                    FileCategory.APK to R.string.cat_apk,
                    FileCategory.ARCHIVES to R.string.cat_archives,
                )
                categoryOptions.forEach { (cat, labelRes) ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onCategorySelect(if (selectedCategory == cat) null else cat) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        modifier = Modifier.testTag("quick_filter_chip_${cat?.name ?: "ALL"}"),
                    )
                }
                Spacer(Modifier.width(4.dp))
                AssistChip(
                    onClick = onSearchAllDevice,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.browse_quick_filter_search_all),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    modifier = Modifier.testTag("browse_quick_filter_search_all"),
                )
            }
        }
    }
}
