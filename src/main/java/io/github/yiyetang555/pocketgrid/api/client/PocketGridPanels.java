package io.github.yiyetang555.pocketgrid.api.client;

import io.github.yiyetang555.pocketgrid.Station;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Client-only API. Register once in the client mod constructor. */
public final class PocketGridPanels {
    public static final int API_VERSION = 1;
    private PocketGridPanels() {}

    public interface View {
        Station station();
        int anchor();
        int progress();
        int energy();
        /** Defensive copy. Cells are row-major, 0..8. */
        ItemStack item(int cell);
    }

    public interface Page {
        /** Draw in [0,54) x [0,54). Slot frames and actual stacks are drawn by PocketGrid. */
        void draw(View view, GuiGraphics graphics, Font font, int mouseX, int mouseY, boolean interactive);
        default Component hint(View view, int x, int y) { return null; }
        /** Left click in a non-slot cell. Real slots always use normal server interaction. */
        default void click(View view, int x, int y) {}
    }

    public record Entry(ResourceLocation id, Station host, Supplier<? extends Page> factory) {}
    private static final Map<ResourceLocation,Entry> REGISTRY = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));

    public static synchronized void register(ResourceLocation id, Station host, Supplier<? extends Page> factory) {
        Objects.requireNonNull(id);
        Objects.requireNonNull(host);
        Objects.requireNonNull(factory);
        if (host == Station.MODULE || host == Station.NONE || host == Station.LEGACY_CUTTER) throw new IllegalArgumentException("Unavailable host");
        if (REGISTRY.putIfAbsent(id, new Entry(id,host,factory)) != null)
            throw new IllegalArgumentException("Duplicate PocketGrid page " + id);
    }

    public static synchronized List<Entry> entries() { return List.copyOf(REGISTRY.values()); }
}
