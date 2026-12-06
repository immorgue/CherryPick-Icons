package com.cosmod.launcherglass.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cosmod.launcherglass.BuildConfig
import com.cosmod.launcherglass.R
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme

@Composable
internal fun OverviewLinks(credits: List<Pair<String, String>>, onTelegram: () -> Unit,
    onSupport: () -> Unit, onAuthor: () -> Unit, onCredit: (String) -> Unit) {
    val dark = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    COUITheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card {
                CardListGroup {
                    item(key = "telegram") {
                        OverviewLink("Telegram", stringResource(R.string.ui_telegram_channel_hint), R.drawable.ic_telegram, onTelegram)
                    }
                    item(key = "support") {
                        OverviewLink(stringResource(R.string.ui_support_project), stringResource(R.string.ui_support_project_hint),
                            R.drawable.ic_app_icon_preset, onSupport)
                    }
                }
            }
            Card {
                OverviewLink("@immorgue", "v${BuildConfig.VERSION_NAME}", onClick = onAuthor)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.ui_credits_title), Modifier.padding(start = 16.dp).semantics { heading() },
                    color = COUITheme.colorScheme.labelSecondaryVariant, style = COUITheme.textStyles.bodyS)
                Card {
                    CardListGroup {
                        for ((name, url) in credits) item(key = url) { OverviewLink(name, onClick = { onCredit(url) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewLink(title: String, summary: String? = null, icon: Int? = null, onClick: () -> Unit) {
    val startAction: (@Composable () -> Unit)? = if (icon == null) null else {
        { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(22.dp),
            tint = COUITheme.colorScheme.primary) }
    }
    BasicComponent(title = title, summary = summary, onClick = onClick, startAction = startAction, endActions = {
        Icon(painterResource(R.drawable.ic_app_icon_chevron), contentDescription = null,
            modifier = Modifier.size(16.dp), tint = COUITheme.colorScheme.labelSecondaryVariant)
    })
}
