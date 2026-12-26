from pathlib import Path
import unittest
def src(name): return Path("src/kr/glassai/app/"+name).read_text(encoding="utf-8")
class ProviderSharePolicy(unittest.TestCase):
    def test_targeted_share_resolves_exact_exported_enabled_activity(self):
        s=src("Ai.java")
        self.assertIn("resolveActivity(targeted, PackageManager.MATCH_DEFAULT_ONLY)",s)
        self.assertIn("resolved.activityInfo.exported && resolved.activityInfo.enabled",s)
        self.assertIn("pkg.equals(resolved.activityInfo.packageName)",s)
        self.assertIn('manualShare_',s)
        self.assertIn("Intent.createChooser",s)
    def test_photo_monitor_requires_confirmed_count_and_separate_alias(self):
        s=src("DotCallService.java")
        self.assertIn("photoComposerReady(root, box, send, expectedPhotos)",s)
        self.assertIn("only(items, SEND, false)",s)
        self.assertIn("submitted = true",s)
        self.assertIn("OVERLAY_GRACE_MS = 3_000",s)
        self.assertIn("learnSendSafe_",src("Store.java"))
        self.assertNotIn('learnSend_" + a.pkg',src("Store.java"))
        self.assertIn("DotCallService.safeSendLabel",src("SettingsActivity.java"))
        self.assertIn("}, photos.size());",src("Asker.java"))
    def test_manual_chooser_never_starts_monitor(self):
        s=src("Asker.java")
        self.assertIn("if (way == Ai.DIRECT)",s)
        self.assertIn("DotCallService.afterShare",s)
        self.assertNotIn("way == Ai.CHOSEN",s)
if __name__=="__main__": unittest.main()

