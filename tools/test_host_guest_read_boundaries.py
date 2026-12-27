"""Source-boundary guardrails; not a substitute for running Android account/UI tests."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "android/app/src/main/kotlin/com/lladlam/melox"


class GuestReadBoundaryTest(unittest.TestCase):
    def test_bilibili_loader_does_not_choose_a_second_title_parser(self):
        source = (ROOT / "ui/player/MeloXProviderLyricsLoader.kt").read_text()
        call = source.split("val titleCandidates = ", 1)[1].split("Log.i(", 1)[0]
        self.assertIn("LegacyBilibiliLyricLookup", call)
        self.assertNotIn("extractTitleCandidates", call)
        adapter = (ROOT / "core/provider/bilibili/LegacyBilibiliLyricLookup.kt").read_text()
        self.assertIn("reviewedCapabilityRead(context, route, PluginCapability.LyricLookup)", adapter)
        self.assertIn(".orCompatibility { compatibility() }", adapter)
        self.assertNotIn("takeIf { current() && it.isNotEmpty()", adapter)

    def test_dispatcher_has_no_source_specific_dependency(self):
        dispatcher = (ROOT / "core/music/provider/ReviewedCapabilityRead.kt").read_text()
        self.assertNotIn("com.lladlam.melox.core.provider.", dispatcher)
        self.assertIn("capability in it.manifest.capabilities", dispatcher)
        self.assertIn("!accepts(plugin)", dispatcher)
        self.assertIn("registry[route.source] === plugin && route.approved(plugin.archiveDigest)", dispatcher)

    def test_all_six_private_jellyfin_catalog_calls_carry_the_server_and_account_lease(self):
        adapter = (ROOT / "core/provider/jellyfin/JellyfinProvider.kt").read_text()
        calls = adapter.split("LegacyJellyfinSearch.read(context, sessionProvider,")[1:]
        self.assertEqual(len(calls), 6)
        for call in calls:
            self.assertIn("plugin, current ->", call.splitlines()[0])
            self.assertTrue(call.splitlines()[1].endswith(", current)"))
        selector = (ROOT / "core/provider/jellyfin/LegacyJellyfinSearch.kt").read_text()
        read = selector.split("suspend fun <T : Any> read(", 1)[1].split("suspend fun <T> readScoped", 1)[0]
        for guard in ["packageCurrent()", "session() == legacy", "lan.stamp() == stamp",
                      "sameLibrary(legacy, account.id, account.subtitle)", "fetch(this, ::current)"]:
            self.assertIn(guard, read)

    def test_composition_keeps_session_reads_and_constructors_out_of_registry(self):
        provider = ROOT / "core/music/provider"
        catalog = (provider / "LegacyProviderCatalog.kt").read_text()
        registry = (provider / "MeloXMusicProviders.kt").read_text()
        self.assertNotIn("com.lladlam.melox.core.provider.", catalog)
        self.assertNotIn("MusicSource.", registry)
        self.assertNotIn("SessionStore", (provider / "LegacyProviderFactories.kt").read_text())
        names = {"Spotify", "Local", "Jellyfin", "Bilibili", "Netease", "QQMusic", "Kugou",
                 "KugouLite", "Kuwo", "Qishui", "YouTubeMusic", "AppleMusic"}
        descriptors = [p for p in (ROOT / "core/provider").glob("*/*Compatibility.kt")
                       if " = LegacyProviderRegistration(" in p.read_text()]
        self.assertEqual(names, {p.stem.removesuffix("Compatibility") for p in descriptors})
        self.assertEqual(len(names), len(descriptors))

    def test_transfer_uses_selected_provider_instead_of_constructing_native_clients(self):
        core = (ROOT / "core/music/provider/PlaylistMigration.kt").read_text()
        self.assertNotIn("Netease", core)
        self.assertNotIn("MusicSource.", core)
        self.assertIn("transfer.createDestination(playlist.title)", core)
        self.assertIn("transfer.append(match, destination)", core)
        self.assertIn("unchanged(target.id)", core)
        adapter = (ROOT / "core/provider/netease/NeteasePlaylistTransfer.kt").read_text()
        self.assertIn("operations.createPlaylist(title, privatePlaylist = true)", adapter)
        self.assertIn("readCookie() == initial", adapter)
        self.assertEqual(adapter.count("operations.addSongToPlaylist("), 1)

    def test_no_uncaptured_write_fallback_survives_in_migration(self):
        core = (ROOT / "core/music/provider/PlaylistMigration.kt").read_text()
        self.assertIn("val transfer = checkNotNull(writer)", core)
        self.assertNotIn("(provider as PlaylistCreateCapability).createPlaylist(", core)
        self.assertNotIn("(provider as PlaylistWriteCapability).addTrackToPlaylist(", core)
        bindings = {
            "spotify/SpotifyProvider": "api.createPlaylist(name, before)",
            "jellyfin/JellyfinProvider": "api.post(before.session,",
            "youtubemusic/YouTubeMusicProvider": 'put("name", title.ifBlank { "New playlist" }), before)',
            "local/LocalProvider": "repository.transaction {",
        }
        for name, witness in bindings.items():
            source = (ROOT / ("core/provider/" + name + ".kt")).read_text().split("override fun bindDestination", 1)[1]
            self.assertIn(witness, source.split("override suspend fun", 1)[0])
