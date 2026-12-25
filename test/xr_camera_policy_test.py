"""Source wiring guardrails (not a hardware test)."""
from pathlib import Path
import unittest
class XRPolicy(unittest.TestCase):
    def test_official_projected_context_no_private_apis(self):
        src=Path("src/kr/glassai/app/Glasses.java").read_text()
        self.assertNotIn("hasCustomCameraSupport", src)
        self.assertNotIn("ProjectionDevice", src)
        self.assertIn("ProjectedContext.createProjectedDeviceContext", src)
        self.assertIn("ProjectedContext.isProjectedDeviceContext", src)
        self.assertIn("Context.DEVICE_ID_DEFAULT", src)
    def test_device_permission_independent_of_phone(self):
        src=Path("src/kr/glassai/app/MainActivity.java").read_text()
        self.assertNotIn("granted(Manifest.permission.CAMERA)", src)
        g=Path("src/kr/glassai/app/Glasses.java").read_text()
        self.assertIn("a.requestPermissions(new String[]{Manifest.permission.CAMERA}, code, deviceId)", g)
    def test_no_capture_on_poll_or_permission_callback(self):
        src=Path("src/kr/glassai/app/MainActivity.java").read_text()
        watch=src.split("private void watchPhoto()")[1].split("private void closeWaiting()")[0]
        self.assertNotIn("tryShoot()", watch)
        self.assertIn("setOnClickListener", src.split("private void showWaiting")[1].split("private void watchPhoto")[0])
if __name__ == "__main__":
    unittest.main()
