package de.mb.heldensoftware.customentries.plugin;

import de.mb.heldensoftware.customentries.update.StandalonePluginUpdater;
import de.mb.heldensoftware.customentries.update.UpdaterThread;

public class CustomEntryStandalonePlugin extends CustomEntryMenuPlugin {
    private static boolean updateCheckStarted = false;

    public CustomEntryStandalonePlugin() {
        if (!updateCheckStarted && System.getenv("HELDENSOFTWARE_DISABLE_UPDATER") == null) {
            updateCheckStarted = true;
            new UpdaterThread(new HeldenbogenUpdater()).start();
        }
    }

    public static class HeldenbogenUpdater extends StandalonePluginUpdater {
        public HeldenbogenUpdater() {
            super("Eigene-Erweiterungen-Plugin", "https://www.mk-bauer.de/helden-software/index.php", "customentryloader", null);
        }
    }
}
