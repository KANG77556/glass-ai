from pathlib import Path
import unittest
class UpdateCandidatePolicy(unittest.TestCase):
    def test_current_camera_review(self):
        src=Path("src/kr/glassai/app/MainActivity.java").read_text()
        single=src.split("private void askPhoto()")[1].split("private void tryShoot()")[0]
        self.assertNotIn("sendOne(",single)
        completed=src.split("private void shotDone(")[1].split("private String shootHint")[0]
        self.assertIn("reviewPhoto(photo",completed)
        self.assertNotIn("send(Collections.singletonList(photo))",completed)
        watch=src.split("private void watchPhoto()")[1].split("private void closeWaiting()")[0]
        self.assertNotIn("sendOne(",watch)
        self.assertIn("reviewPhoto(",watch)
    def test_update_identity(self):
        s=Path("build.gradle").read_text()
        self.assertIn("applicationId 'kr.glassai.next'",s)
        self.assertIn("versionCode 11",s)
        self.assertIn("versionName '0.8.1'",s)
        self.assertIn("minSdk 31",s)
        self.assertIn("targetSdk 36",s)
if __name__=="__main__":
    unittest.main()
