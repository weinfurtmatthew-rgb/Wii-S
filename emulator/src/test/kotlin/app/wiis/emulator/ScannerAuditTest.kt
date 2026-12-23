package app.wiis.emulator

import org.junit.Assert.assertFalse
import org.junit.Test

/** Backend audit (0.8.2-i10): folder rules of the ROM scanner, with names a real library has. */
class ScannerAuditTest {
    @Test fun `a game folder whose name merely contains bios is still scanned`() {
        // isSupportFolder uses `"bios" in normalize(name)`, so these whole games disappear without a word.
        for (name in listOf("BioShock", "Bioshock Infinite", "Biosphere", "Antibiosis")) {
            assertFalse("\"$name\" is skipped as a BIOS folder", RomScanner.isSupportFolder(name))
        }
    }

    @Test fun `real bios folders are still skipped`() {
        for (name in listOf("bios", "BIOS", "psx_bios", "System BIOS", "firmware", "keys")) {
            org.junit.Assert.assertTrue(name, RomScanner.isSupportFolder(name))
        }
    }
}
