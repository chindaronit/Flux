package com.flux.ui.screens.settings

import com.flux.ui.common.readableWidth
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.flux.navigation.FluxNavigator
import com.flux.BuildConfig
import com.flux.R
import com.flux.navigation.NavRoutes
import com.flux.ui.common.BasicScaffold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun About(navController: FluxNavigator, radius: Int) {
    val context = LocalContext.current
    val appName = stringResource(R.string.app_name)
    val appShareInfo = stringResource(R.string.shareContent)

    BasicScaffold(
        title = stringResource(R.string.About),
        onBackClicked = { navController.popBackStack() }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding).readableWidth(maxWidth = 1040.dp)
                .padding(16.dp, 8.dp, 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                SingleSettingOption(
                    radius,
                    stringResource(R.string.app_name),
                    description = stringResource(R.string.made_in_india),
                    leadingIcon = SettingIcon.Resource(R.mipmap.ic_launcher_foreground),
                    trailingIcon = SettingIcon.Resource(R.drawable.india),
                    textStyle = MaterialTheme.typography.titleLarge,
                    last = true,
                ) { }
            }

            item {
                SettingOption(
                    title = stringResource(R.string.Build_type),
                    description = BuildConfig.BUILD_TYPE.uppercase(),
                    icon = Icons.Filled.Settings,
                    radius = shapeManager(radius = radius, isFirst = true),
                    actionType = ActionType.None
                )
            }

            item {
                SettingOption(
                    title = stringResource(R.string.Build_version),
                    description = BuildConfig.VERSION_NAME,
                    icon = Icons.Rounded.Info,
                    radius = shapeManager(radius = radius, isLast = true),
                    actionType = ActionType.None
                )
            }

            item {
                Spacer(Modifier.height(24.dp))
                SettingOption(
                    title = stringResource(R.string.changelog),
                    description = stringResource(R.string.changelog_description),
                    icon = Icons.Rounded.Commit,
                    radius = shapeManager(radius = radius, isFirst = true),
                    actionType = ActionType.CUSTOM,
                    onCustomClick = { navController.navigate(NavRoutes.Changelog.route) }
                )
            }

            item {
                SettingOption(
                    title = stringResource(R.string.license),
                    description = stringResource(R.string.license_gpl3_only),
                    icon = Icons.AutoMirrored.Rounded.Article,
                    radius = shapeManager(radius = radius),
                    actionType = ActionType.None
                )
            }

            item {
                SettingOption(
                    title = stringResource(R.string.Source_Code),
                    description = stringResource(R.string.Github_Repository),
                    icon = Icons.Rounded.Code,
                    radius = shapeManager(radius = radius, isLast = true),
                    actionType = ActionType.LINK,
                    linkClicked = {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            "https://github.com/chindaronit/Flux".toUri()
                        )
                        context.startActivity(intent)
                    }
                )
            }

            item {
                Spacer(Modifier.height(24.dp))
                SettingOption(
                    title = stringResource(R.string.user_guide_title),
                    description = stringResource(R.string.user_guide_description),
                    icon = Icons.Outlined.Info,
                    radius = shapeManager(radius = radius, isFirst = true),
                    actionType = ActionType.LINK,
                    linkClicked = {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            "https://github.com/chindaronit/Flux/blob/master/Guide.md".toUri()
                        )
                        context.startActivity(intent)
                    }
                )
            }

            item {
                SettingOption(
                    title = stringResource(R.string.privacy_policy_title),
                    description = stringResource(R.string.privacy_policy_description),
                    icon = Icons.Rounded.PrivacyTip,
                    radius = shapeManager(radius = radius, isLast = true),
                    actionType = ActionType.LINK,
                    linkClicked = {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            "https://github.com/chindaronit/Flux/blob/master/PRIVACY_POLICY.md".toUri()
                        )
                        context.startActivity(intent)
                    }
                )
            }

            item {
                Spacer(Modifier.height(24.dp))
                SettingOption(
                    title = stringResource(R.string.share),
                    description = stringResource(R.string.share_description),
                    icon = Icons.Rounded.IosShare,
                    radius = shapeManager(radius = radius, isBoth = true),
                    actionType = ActionType.LINK,
                    linkClicked = {
                        val sendIntent = Intent(Intent.ACTION_SEND)
                        sendIntent.type = "text/plain"
                        sendIntent.putExtra(Intent.EXTRA_TITLE, appName)
                        sendIntent.putExtra(Intent.EXTRA_TEXT, appShareInfo)
                        context.startActivity(Intent.createChooser(sendIntent, null))
                    }
                )
            }
        }
    }
}