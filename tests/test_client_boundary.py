"""Client contracts that must follow the independently shipped app."""
from pathlib import Path
import unittest
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]


class ClientBoundaryTests(unittest.TestCase):
    def test_oauth_callback(self):
        manifest = ElementTree.parse(ROOT / "app/src/main/AndroidManifest.xml")
        ns = "{http://schemas.android.com/apk/res/android}"
        callback = [item for item in manifest.iter("data")
                    if item.get(ns + "host") == "remote.arthexis.com"]
        self.assertEqual(len(callback), 1)
        self.assertEqual(callback[0].get(ns + "scheme"), "https")
        self.assertEqual(callback[0].get(ns + "path"), "/oauth/android/callback")

    def test_update_provider_is_private_and_scoped_to_each_package(self):
        manifest = ElementTree.parse(ROOT / "app/src/main/AndroidManifest.xml")
        ns = "{http://schemas.android.com/apk/res/android}"
        providers = [p for p in manifest.iter("provider")
                     if p.get(ns + "name") == "androidx.core.content.FileProvider"]
        self.assertEqual(len(providers), 1)
        self.assertEqual(providers[0].get(ns + "authorities"), "${applicationId}.updates")
        self.assertEqual(providers[0].get(ns + "exported"), "false")
        self.assertEqual(providers[0].get(ns + "grantUriPermissions"), "true")

    def test_android_simulator_components_are_absent(self):
        android = ROOT / "app/src"
        retired = (
            "main/java/com/arthexis/gwayremote/SimulatorControls.kt",
            "main/java/com/arthexis/gwayremote/SimulatorActivitySummary.kt",
            "main/java/com/arthexis/gwayremote/panels/SimulatorUnifiedPanel.kt",
            "test/java/com/arthexis/gwayremote/SimulatorPanelMigrationTest.kt",
            "test/java/com/arthexis/gwayremote/SimulatorPeerSelectionTest.kt",
        )
        for path in retired:
            with self.subTest(path=path):
                self.assertFalse((android / path).exists())

    def test_no_simulator_execution_wiring(self):
        source = ROOT / "app/src/main/java/com/arthexis/gwayremote"
        for path in (
            "MainActivity.kt",
            "ui/shell/CompanionScreen.kt",
            "ModuleRegistry.kt",
            "features/operations/OperationModulePage.kt",
            "features/operations/ModuleOperationViewModel.kt",
            "OperationRegistry.kt",
            "OperationViewModel.kt",
            "RefreshRegistry.kt",
            "features/deployments/DeploymentsPanel.kt",
        ):
            with self.subTest(path=path):
                self.assertNotIn("simulator", (source / path).read_text(encoding="utf-8").lower())
