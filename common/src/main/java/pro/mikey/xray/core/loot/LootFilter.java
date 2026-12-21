package pro.mikey.xray.core.loot;

import net.minecraft.network.chat.Component;

import java.util.Locale;

/// Which loot containers to show
public enum LootFilter {
    ALL,
    UNLOOTED,
    LOOTED;

    public boolean shows(LootState state) {
        return switch (this) {
            case ALL -> true;
            case UNLOOTED -> state == LootState.UNLOOTED;
            case LOOTED -> state == LootState.LOOTED;
        };
    }

    public LootFilter next() {
        return values()[(this.ordinal() + 1) % values().length];
    }

    public String id() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    public Component label() {
        return Component.translatable("xray.loot.filter." + this.id());
    }

    public static LootFilter fromId(String id) {
        for (LootFilter filter : values()) {
            if (filter.id().equals(id)) {
                return filter;
            }
        }

        return ALL;
    }
}
