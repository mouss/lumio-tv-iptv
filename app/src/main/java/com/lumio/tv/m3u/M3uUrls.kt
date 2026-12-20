package com.lumio.tv.m3u

import com.lumio.tv.account.Account
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.xtream.XtreamUrls

/** URL jouable d'une chaîne du Direct, selon le type de compte. Jamais journalisée ni affichée. */
fun liveUrlResolver(account: Account): (ChannelEntity) -> String = when (account) {
    is XtreamAccount -> { channel -> XtreamUrls.live(account, channel.streamId) }
    is M3uAccount -> {
        val credentials = M3uCredentials.of(account)
        val resolver: (ChannelEntity) -> String = { channel -> credentials.resolve(channel.streamUrl.orEmpty()) }
        resolver
    }
}
