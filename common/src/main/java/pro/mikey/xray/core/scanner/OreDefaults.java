package pro.mikey.xray.core.scanner;

import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import pro.mikey.xray.XRay;

import java.awt.Color;
import java.util.*;

/// The list everyone starts with, made from whichever ores are installed.
///
/// Mods tag their ores by material, like c:ores/iron, so there's one entry per material that covers all of its variants
/// rather than one for each block. In a large pack that's the difference between a list of tens and a list of hundreds.
final class OreDefaults {
    private static final String MATERIAL_PREFIX = "ores/";

    // The ores worth having at the top of the list
    private static final List<String> FIRST = List.of("allthemodium", "vibranium", "unobtainium", "netherite_scrap", "diamond", "emerald");

    private static final Map<String, Integer> COLORS = new HashMap<>();

    static {
        // Vanilla
        COLORS.put("coal", 0x3A3A3A);
        COLORS.put("copper", 0xE0734D);
        COLORS.put("diamond", 0x4AEDD9);
        COLORS.put("emerald", 0x17DD62);
        COLORS.put("gold", 0xFFD700);
        COLORS.put("iron", 0xD8AF93);
        COLORS.put("lapis", 0x2B5CE0);
        COLORS.put("netherite_scrap", 0x8B5A3C);
        COLORS.put("quartz", 0xF2EBE4);
        COLORS.put("redstone", 0xFF0000);

        // All the Mods
        COLORS.put("allthemodium", 0xFFB300);
        COLORS.put("vibranium", 0x1DE9B6);
        COLORS.put("unobtainium", 0xC63DFF);

        // Common metals
        COLORS.put("aluminum", 0xD5DCE4);
        COLORS.put("azure_silver", 0x8FB8FF);
        COLORS.put("cloggrum", 0x9C8A6A);
        COLORS.put("crimson_iron", 0xF0568C);
        COLORS.put("desh", 0xD9713C);
        COLORS.put("froststeel", 0x9FE3F5);
        COLORS.put("iesnium", 0x5AD6E8);
        COLORS.put("iridium", 0xE6F0FA);
        COLORS.put("lead", 0x6C6FA8);
        COLORS.put("nickel", 0xE3DBA0);
        COLORS.put("osmium", 0x9CC3DB);
        COLORS.put("platinum", 0xA9E4F2);
        COLORS.put("regalium", 0xE8C547);
        COLORS.put("silver", 0xC9DCEB);
        COLORS.put("tin", 0xB5CBD6);
        COLORS.put("titanium", 0xB9A8CF);
        COLORS.put("utherium", 0xE0403A);
        COLORS.put("zinc", 0xB8D1AC);

        // Uranium shares its color between mods
        COLORS.put("uraninite", 0x3BF03B);
        COLORS.put("uranium", 0x6BE34A);

        // Gems and minerals
        COLORS.put("amber", 0xFF9A1F);
        COLORS.put("arcane_crystal", 0xE07CFF);
        COLORS.put("cinnabar", 0xD93B2B);
        COLORS.put("dimensional_shard", 0x9FF5FF);
        COLORS.put("fluorite", 0x7FE8C0);
        COLORS.put("inferium", 0x7BD420);
        COLORS.put("peridot", 0x9BE02E);
        COLORS.put("prosperity", 0xCFE9EE);
        COLORS.put("rose_quartz", 0xFF7F9A);
        COLORS.put("ruby", 0xF0243C);
        COLORS.put("salt", 0xFFF4EC);
        COLORS.put("sapphire", 0x2A6BFF);
        COLORS.put("soulium", 0x7A4A2E);
        COLORS.put("sulfur", 0xF5E642);
        COLORS.put("topaz", 0xFFB347);
        COLORS.put("vinteum", 0x5B6CF0);
    }

    private OreDefaults() {
    }

    static List<ScanType> create() {
        List<HolderSet.Named<Block>> materials = new ArrayList<>(BuiltInRegistries.BLOCK.getTags()
                .filter(tag -> isMaterial(tag.key().location()) && tag.size() > 0)
                .toList());

        // Largest first, so a material that's only part of another one, like uraninite_dense, is dropped below
        materials.sort(Comparator.<HolderSet.Named<Block>>comparingInt(HolderSet::size).reversed()
                .thenComparing(tag -> tag.key().location().getPath()));

        Set<Block> covered = new HashSet<>();
        List<Entry> entries = new ArrayList<>();
        for (HolderSet.Named<Block> tag : materials) {
            boolean added = false;
            for (var block : tag) {
                added |= covered.add(block.value());
            }

            if (added) {
                String material = tag.key().location().getPath().substring(MATERIAL_PREFIX.length());
                entries.add(new Entry(material, titleCase(material) + " Ore", tag.key(), null));
            }
        }

        // Not every mod tags its ores by material
        BuiltInRegistries.BLOCK.stream()
                .filter(block -> block.defaultBlockState().is(XRay.XPLAT.oreTag()) || block == Blocks.ANCIENT_DEBRIS)
                .filter(covered::add)
                .forEach(block -> entries.add(new Entry(BuiltInRegistries.BLOCK.getKey(block).getPath(), block.getName().getString(), null, block)));

        entries.sort(Comparator.<Entry>comparingInt(entry -> {
            int index = FIRST.indexOf(entry.id());
            return index < 0 ? FIRST.size() : index;
        }).thenComparing(Entry::name));

        List<ScanType> types = new ArrayList<>();
        for (Entry entry : entries) {
            int order = types.size();
            String color = colorFor(entry.id());
            types.add(entry.tag() != null
                    ? new BlockTagScanType(entry.tag(), entry.name(), color, order)
                    : new BlockScanType(entry.block(), entry.name(), color, order));
        }

        return types;
    }

    private static boolean isMaterial(Identifier tag) {
        return tag.getNamespace().equals("c") && tag.getPath().startsWith(MATERIAL_PREFIX);
    }

    /// The same bright color every time for anything without one of its own
    static String colorFor(String id) {
        Integer color = COLORS.get(id);
        int rgb = color != null ? color : Color.HSBtoRGB((id.hashCode() * 0x9E3779B9 >>> 8) / (float) (1 << 24), 0.7F, 1F);
        return String.format("rgb(%d, %d, %d)", rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
    }

    static String titleCase(String id) {
        StringBuilder name = new StringBuilder();
        for (String word : id.split("[_/]")) {
            if (word.isEmpty()) {
                continue;
            }

            if (!name.isEmpty()) {
                name.append(' ');
            }

            name.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
        }

        return name.toString();
    }

    private record Entry(String id, String name, TagKey<Block> tag, Block block) {
    }
}
