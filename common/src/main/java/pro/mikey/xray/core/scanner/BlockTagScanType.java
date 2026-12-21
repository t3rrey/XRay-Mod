package pro.mikey.xray.core.scanner;

import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

/// Every block in a tag, like all the variants of an ore across different stones and mods
public class BlockTagScanType extends ScanType {
    public final TagKey<Block> tag;

    public BlockTagScanType(TagKey<Block> tag, String name, String color, int order) {
        super(Type.BLOCK_TAG, name, color, order, true);
        this.tag = tag;
    }

    public BlockTagScanType(Type type, JsonObject obj) {
        super(type, obj);
        this.tag = TagKey.create(Registries.BLOCK, Identifier.parse(obj.get("tag").getAsString()));
    }

    @Override
    public void forEachBlock(Consumer<Block> consumer) {
        for (var block : BuiltInRegistries.BLOCK.getTagOrEmpty(this.tag)) {
            consumer.accept(block.value());
        }
    }

    @Override
    public String description() {
        return "#" + this.tag.location();
    }

    @Override
    void writeData(JsonObject obj) {
        obj.addProperty("tag", this.tag.location().toString());
    }
}
