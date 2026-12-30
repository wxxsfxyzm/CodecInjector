package io.github.wxxsfxyzm.codecinjector.ssc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class BudsManagersTest {
    @Test public void registersExistingManagersBeforeBuds2Pro() {
        assertEquals(List.of(
                "com.samsung.accessory.budsunitemgr",
                "com.samsung.accessory.paranmgr",
                "com.samsung.accessory.zenithmgr"), BudsManagers.PACKAGES);
        for (String manager : BudsManagers.PACKAGES) {
            assertTrue(BudsManagers.isManagerPackage(manager));
        }
        assertFalse(BudsManagers.isManagerPackage(null));
        assertFalse(BudsManagers.isManagerPackage(""));
        assertFalse(BudsManagers.isManagerPackage("com.samsung.accessory.zenithmgr.extra"));
        assertFalse(BudsManagers.isManagerPackage("com.samsung.accessory.zenith"));
    }

    @Test public void ownsMainAndPrivateProcessesOnly() {
        String manager = BudsManagers.BUDS2_PRO;
        assertTrue(BudsManagers.ownsProcess(manager, manager));
        assertTrue(BudsManagers.ownsProcess(manager, manager + ":remote"));
        assertFalse(BudsManagers.ownsProcess(manager, manager + ".remote"));
        assertFalse(BudsManagers.ownsProcess(manager, manager + "2"));
        assertFalse(BudsManagers.ownsProcess(manager, "other:" + manager));
        assertFalse(BudsManagers.ownsProcess(null, manager));
        assertFalse(BudsManagers.ownsProcess(manager, null));
    }

    @Test public void prefersLegacyControllerEvenWhenMessengerIsListedFirst() {
        String legacy = "com.samsung.accessory.budsunitemgr.core.budscontroller.BudsControllerService";
        String messenger = "com.samsung.accessory.zenithmgr.core.budscontroller.BudsControllerMessengerService";
        assertEquals(legacy, BudsManagers.selectControllerService(
                List.of("com.example.QuickPanelService", messenger, legacy)));
        assertEquals(legacy, BudsManagers.selectControllerService(List.of(legacy, messenger)));
    }

    @Test public void fallsBackToZenithMessengerControllerOnly() {
        String messenger = "com.samsung.accessory.zenithmgr.core.budscontroller.BudsControllerMessengerService";
        assertEquals(messenger, BudsManagers.selectControllerService(
                List.of("com.samsung.accessory.zenithmgr.QuickPanelService", messenger)));
        assertNull(BudsManagers.selectControllerService(List.of(
                "com.example.EvilBudsControllerMessengerService",
                "com.example.BudsControllerMessengerServiceExtra",
                "com.example.QuickPanelService")));
        assertNull(BudsManagers.selectControllerService(Collections.emptyList()));
        assertNull(BudsManagers.selectControllerService(null));
    }

    @Test public void toleratesNullManifestEntries() {
        String messenger = "com.samsung.accessory.zenithmgr.core.budscontroller.BudsControllerMessengerService";
        assertEquals(messenger, BudsManagers.selectControllerService(
                Arrays.asList(null, messenger)));
    }
}
