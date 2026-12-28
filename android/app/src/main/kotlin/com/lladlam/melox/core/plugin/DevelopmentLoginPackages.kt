package com.lladlam.melox.core.plugin

import com.lladlam.melox.BuildConfig
import com.lladlam.melox.core.music.model.SourceId

/** Development login tests only. Not a grant for catalog migration, native media, or writes. */
internal object DevelopmentLoginPackages {
    private val login = mapOf(
        "plugin:org.melox.netease" to "79ab0ca485ab4fd4705d6a1e6ce029767ff132f0c3efc767b1df263ee5576a31",
        "plugin:org.melox.qqmusic" to "98442f9a1ea88e4ac8a5bcac13b1e0c14cf3c47fd8b28e1e440c2d05abdb2785",
        "plugin:org.melox.kuwo" to "498b2453c19bd93acd7598bada5718edd2ce2c9872053a77cbbda342fcc4924f",
        "plugin:org.melox.kugou" to "4dc7d428304dcda94fd2f53a082eb3add199a6dc0a2df537abd13aa313dd8225",
        "plugin:org.melox.kugou-lite" to "8acdcf882493c3916b0e1db24aa09ea4577bca6f355179eb53c0670f44488b69",
        "plugin:org.melox.qishui" to "465fedb40f14b05d2ef5b52015c7076f24a1f17194aa37b74c88882596734464",
        "plugin:org.melox.youtube-music" to "4085996ab5f5554e782b25ebddd74e560af83f6e89b2c012ee58ade5db0ea22c",
        "plugin:org.melox.spotify" to "0a131bae88078c22c90b92f69046375f26e5f0af09a433583002a119dde13726",
    )
    fun matches(id: SourceId, archive: String): Boolean =
        BuildConfig.BUILD_TYPE in setOf("debugPerf", "debug") && BuildConfig.APPLICATION_ID.endsWith(".dev") &&
            login[id.value] == archive
}
