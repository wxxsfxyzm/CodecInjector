package io.github.wxxsfxyzm.codecinjector.ssc;

import java.util.List;

/**
 * The Galaxy Buds manager packages whose settings and SPP session this module can reuse.
 *
 * <p>Kept as plain data and string operations so routing rules can be unit-tested on the host.
 */
final class BudsManagers {
    /** Unified manager: Galaxy Buds4 / Buds4 Pro. */
    static final String UNIFIED = "com.samsung.accessory.budsunitemgr";
    /** Per-model manager currently used by Galaxy Buds3 Pro. */
    static final String BUDS3_PRO = "com.samsung.accessory.paranmgr";
    /** Per-model manager used by Galaxy Buds2 Pro (verified in the 8.0.25081451 APK). */
    static final String BUDS2_PRO = "com.samsung.accessory.zenithmgr";

    static final List<String> PACKAGES = List.of(UNIFIED, BUDS3_PRO, BUDS2_PRO);

    /**
     * Controller service suffixes in preference order. Zenith has the messenger service; older
     * managers keep their original service even if they also start exposing the new one.
     */
    static final List<String> CONTROLLER_SERVICE_SUFFIXES = List.of(
            ".BudsControllerService", ".BudsControllerMessengerService");

    private BudsManagers() {
    }

    static boolean isManagerPackage(String packageName) {
        return packageName != null && PACKAGES.contains(packageName);
    }

    /** True for a manager's main process or one of its colon-separated private processes. */
    static boolean ownsProcess(String manager, String processName) {
        return manager != null && processName != null
                && (processName.equals(manager) || processName.startsWith(manager + ":"));
    }

    /**
     * Picks a controller service from the manager's own manifest. Legacy suffix wins across all
     * candidates; the messenger fallback is only considered when no legacy service exists.
     */
    static String selectControllerService(Iterable<String> serviceNames) {
        if (serviceNames == null) return null;
        for (String suffix : CONTROLLER_SERVICE_SUFFIXES) {
            for (String name : serviceNames) {
                if (name != null && name.endsWith(suffix)) return name;
            }
        }
        return null;
    }
}
