package pro.mikey.xray.compat;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pro.mikey.xray.XRay;
import pro.mikey.xray.core.loot.LootSource;

public class Compatability {
    private static final Logger LOGGER = LoggerFactory.getLogger(Compatability.class);

    public static void init() {
        if (XRay.XPLAT.isModLoaded("iris")) {
            IrisCompat.init();
        }
    }

    /// @return null when nothing installed can tell loot containers apart
    @Nullable
    public static LootSource createLootSource() {
        if (!XRay.XPLAT.isModLoaded("lootr")) {
            return null;
        }

        try {
            return new LootrCompat();
        } catch (LinkageError e) {
            LOGGER.error("This version of Lootr isn't supported, loot can't be shown", e);
            return null;
        }
    }
}
