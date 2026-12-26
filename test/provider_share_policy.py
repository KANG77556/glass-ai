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
    def test_photo_fill_and_versioned_check_results(self):
        s=src("DotCallService.java")
        self.assertIn("!photoFillAttempted",s)
        self.assertIn("edits == 1 && markers == expectedPhotos && proof > 0",s)
        self.assertIn("box.isShowingHintText()",s)
        self.assertIn("photoFillAttempted = true",s)
        check=src("CheckActivity.java")
        self.assertIn('store.note(resultKey(key), "")',check)
        self.assertIn('"check_" + version + "_" + key',check)
        self.assertIn("trial != runId",check)
        self.assertIn("CheckActivity.results(store, version(c))",src("Report.java"))
    def test_structural_diagnostic_is_not_attachment_proof(self):
        s=src("DotCallService.java")
        self.assertIn("photoShape(root, box)",s)
        self.assertIn("nearImages=",s)
        self.assertIn("rootCategory(root, foreground)",s)
        self.assertIn("MANUAL_PHOTO",s)
        shape=s.split("private static String photoShape")[1].split("private static boolean photoQuestionMatches")[0]
        self.assertNotIn("getViewIdResourceName",shape)
        self.assertNotIn("node.getText()",shape)
        self.assertNotIn("photoComposerReady",shape)
        self.assertIn("DotCallService.MANUAL_PHOTO.equals(problem)",src("CheckActivity.java"))
if __name__=="__main__": unittest.main()

