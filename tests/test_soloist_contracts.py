"""Static checks for release-only logging and thread/notification boundaries."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app/src/main/java/dev/lelonio/square/playback"
CORE = ROOT / "core/src/main/java/dev/lelonio/square"
NATIVE = ROOT / "native"
SPIRC = (NATIVE / "vendor/librespot-connect/src/spirc.rs").read_text()


class SoloistContracts(unittest.TestCase):
    def test_native_logging_is_opt_in_for_debug_only(self):
        init = (NATIVE / "src/lib.rs").read_text().split("fn JNI_OnLoad", 1)[1]
        self.assertIn('cfg(all(target_os = "android", feature = "device-log"))', init.split("android_logger::init_once")[0])
        # Only this crate's lines: librespot's can hold the account and whole payloads.
        self.assertIn(".filter_level(log::LevelFilter::Off)", init)
        self.assertEqual(1, init.count(".filter_module("))
        # And no song in them, whatever an error quotes.
        self.assertIn("out.write_str(&without_uris(&line))", init)
        self.assertNotIn("the player is on {uri}", (NATIVE / "src/engine.rs").read_text())
        # A library of its own, which only the debug variant has among its sources.
        gradle = (ROOT / "core/build.gradle.kts").read_text()
        self.assertEqual(['    if (nativeLog) sourceSets["debug"].jniLibs.srcDir(nativeLogLibs)'],
                         [line for line in gradle.splitlines() if "srcDir(nativeLogLibs)" in line])
        self.assertIn('findProperty("fluidify.nativeLog") as String?) == "true"', gradle)
        self.assertEqual(1, gradle.count('"device-log"'))
        self.assertIn("cargoNdk(file(\"src/main/jniLibs\"), features = emptyList())", gradle)
        self.assertNotIn("default = [", (NATIVE / "Cargo.toml").read_text())
        self.assertNotIn("Authenticated as '{username}'", (NATIVE / "vendor/librespot-core/src/session.rs").read_text())
        self.assertNotIn('streaming as {:?}", audio_item.name', (NATIVE / "vendor/librespot-playback/src/player.rs").read_text())
        self.assertNotIn('connect asked for {:?}", request.command', SPIRC)
        self.assertNotIn('device became inactive: cluster update', SPIRC)

    def test_playback_logs_omit_ids_and_release_traffic(self):
        remote = (CORE / "data/RemoteConnect.kt").read_text()
        self.assertNotIn("this device is $ownId", remote)
        self.assertNotIn("could not remove ${item.uri}", remote)
        player = (CORE / "playback/LibrespotPlayer.kt").read_text()
        self.assertNotIn("engine $type $uri", player)
        self.assertNotIn("first=${mediaItems", player)
        sample = (APP / "SoloistLink.kt").read_text().split("fun sample(event: String)", 1)[1]
        self.assertIn("BuildConfig.DEBUG", sample.split("android.os.Process.myUid()")[0])

    def test_cleanup_does_not_enter_the_engine_monitor_on_main(self):
        link = (APP / "SoloistLink.kt").read_text()
        cleanup = link.split("fun pauseAbandonedTrial(", 1)[1].split("companion object")[0]
        self.assertLess(cleanup.index("io.launch"), cleanup.index("engine.send"))
        self.assertIn("generation", cleanup)
        self.assertIn("deviceId", cleanup)

    def test_load_cannot_exit_before_notify_for_a_repeat_refill(self):
        after_load = SPIRC.split("self.load_track_owned(cmd_options.start_playing", 1)[1].split("Ok(true)", 1)[0]
        self.assertNotIn("self.handle_repeat_context(true)?", after_load)

    def test_cluster_lock_is_dropped_before_formatting_queue_rows(self):
        read = (NATIVE / "src/remote.rs").read_text().split("pub fn queue_for_edit()", 1)[1].split("fn edit_snapshot")[0]
        self.assertLess(read.index("drop(guard)"), read.index("edit_snapshot"))


if __name__ == "__main__":
    unittest.main()
