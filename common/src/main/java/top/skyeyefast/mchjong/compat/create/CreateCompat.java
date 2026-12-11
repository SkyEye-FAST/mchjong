package top.skyeyefast.mchjong.compat.create;

import com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem;
import net.minecraft.world.item.Item;

/** Initialized by the loader's item registration only when Create is present. */
public final class CreateCompat {
    public static final Item PRINTING_PLATE = new Item(new Item.Properties().stacksTo(1));
    public static final Item INCOMPLETE_BOX = new SequencedAssemblyItem(new Item.Properties().stacksTo(1));
    public static final Item INCOMPLETE_SHUFFLING_MECHANISM = new SequencedAssemblyItem(new Item.Properties().stacksTo(1));
    public static final Item INCOMPLETE_ELECTRONIC_SCORER = new SequencedAssemblyItem(new Item.Properties().stacksTo(1));

    private CreateCompat() {}

}
