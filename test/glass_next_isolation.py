from pathlib import Path
import unittest
A=lambda p: Path(p).read_text(encoding="utf-8")
class SeparateApp(unittest.TestCase):
    def test_distinct_identity(self):
        self.assertIn("applicationId 'kr.glassai.next'", A("build.gradle"))
        manifest=A("AndroidManifest.xml")
        self.assertIn('android:authorities="kr.glassai.next.share"',manifest)
        self.assertNotIn('kr.glassai.app.listen',manifest)
        self.assertNotIn('kr.glassai.app.glass',manifest)
        self.assertIn('android:allowBackup="false"',manifest)
        self.assertIn('Glass AI Next',A("res/values/values.xml"))
        self.assertIn('kr.glassai.next.share',A("src/kr/glassai/app/ShareProvider.java"))
        self.assertNotIn('android:targetPackage="kr.glassai.app"',A("res/xml/shortcuts.xml"))
    def test_no_old_update_endpoint(self):
        manifest=A("AndroidManifest.xml")
        self.assertNotIn('android.permission.REQUEST_INSTALL_PACKAGES',manifest)
        self.assertNotIn('android:name=".UpdateJob"',manifest)
        self.assertNotIn('android:name=".Updater"',manifest)
        self.assertNotIn('raw.githubusercontent.com/KANG77556/glass-ai/main/release/',A("src/kr/glassai/app/Updater.java"))
    def test_private_capture_and_legacy_automation_guard(self):
        self.assertIn('ShareProvider.newFile(host)',A("src/kr/glassai/app/Glasses.java"))
        self.assertNotIn('Pictures/GlassAI',A("src/kr/glassai/app/Glasses.java"))
        self.assertIn("LegacyGuard.active",A("src/kr/glassai/app/DotCallService.java"))
        self.assertIn("LegacyGuard.active",A("src/kr/glassai/app/AutoAsk.java"))
if __name__=="__main__": unittest.main()

