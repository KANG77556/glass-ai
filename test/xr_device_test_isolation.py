from pathlib import Path
from xml.etree import ElementTree as ET
import unittest
A="{http://schemas.android.com/apk/res/android}"
class TestIsolation(unittest.TestCase):
    def test_distinct_package_and_only_camera_permission(self):
        p=Path("xr-device-test/AndroidManifest.xml")
        self.assertTrue(p.is_file(), "isolated test manifest missing")
        r=ET.parse(p).getroot()
        self.assertEqual({e.get(A+"name") for e in r.findall("uses-permission")},{"android.permission.CAMERA"})
        app=r.find("application")
        self.assertEqual(app.get(A+"label"),"Glass AI XR Test")
        self.assertEqual(app.get(A+"allowBackup"),"false")
        self.assertFalse(app.findall("service"))
        self.assertFalse(app.findall("provider"))
        self.assertFalse(app.findall("receiver"))
        self.assertIn("applicationId 'kr.glassai.xrtest'",Path("build.gradle").read_text())
    def test_private_image_and_no_external_transfer(self):
        p=Path("xr-device-test/src/kr/glassai/app/Glasses.java")
        self.assertTrue(p.is_file(),"isolated camera source missing")
        s=p.read_text()
        self.assertIn("getCacheDir()",s)
        self.assertNotIn("MediaStore",s)
        self.assertNotIn("hasCustomCameraSupport",s)
        self.assertIn("ProjectedContext.createProjectedDeviceContext",s)
if __name__=="__main__":
    unittest.main()
