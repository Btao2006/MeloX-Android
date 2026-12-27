"""Regression fence: compatibility auth remains local and an unavailable source is not a grant."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / 'android/app/src/main/kotlin/com/lladlam/melox'
def file(name):
    return next(ROOT.rglob(name + '.kt')).read_text()

class MediaAccountBoundary(unittest.TestCase):
    def test_router_and_toggle_do_not_read_native_credentials(self):
        for source in (file('ReviewedDownloadRoute'), file('PlaybackAccountStore')):
            for token in ('.token', '.fields', 'SessionStore', 'parseCookie(', '.ticket', '.musicKey', '.sessData'):
                self.assertNotIn(token, source)
    def test_explicit_capabilities_and_reset_slots(self):
        caps = {re.search(r'source = MusicSource\.(\w+)',p.read_text())[1]:p.read_text()
            for p in ROOT.glob('core/provider/*/*Compatibility.kt') if 'LegacyProviderRegistration(' in p.read_text()}
        self.assertEqual({s for s,f in caps.items() if 'clearPlaybackAccount =' in f}, {'Netease','QQMusic','Kugou','Kuwo'})
        self.assertEqual({s for s,f in caps.items() if 'matchesLinked =' in f}, {'Netease','QQMusic','Kugou','KugouLite','Kuwo','Bilibili'})
        self.assertEqual({s for s,f in caps.items() if 'bindUnlinked =' in f}, {'Netease','QQMusic','Kugou','KugouLite','Kuwo','Bilibili','Qishui'})
        self.assertEqual({s for s,f in caps.items() if 'captureTaskStamp =' in f}, {'Netease','QQMusic','Kugou','KugouLite','Kuwo','Bilibili','Qishui','Spotify','YouTubeMusic'})
    def test_media_checks_remain_at_use_time(self):
        s = file('ReviewedDownloadRoute')
        for fragment in ['lease(plugin.archiveDigest)','it.policy == plugin.manifest.authentication','it.linkedFingerprint != null',
                         'registry[route.source] === plugin','vault.sessionStamp() == stamp && sameAccount()',
                         'result.nativeMediaCurrent?.invoke() != false','result.credentialReference != null']:
            self.assertIn(fragment,s)

if __name__ == '__main__': unittest.main()
