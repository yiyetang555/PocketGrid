package io.github.yiyetang555.pocketgrid.client;

import io.github.yiyetang555.pocketgrid.Station;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Sample the idle and active layers in the same coordinate system as the vanilla GUI. */
final class FurnaceGauge {
    private record Art(ResourceLocation background, ResourceLocation fire, ResourceLocation arrow) {
        Art(String type) {
            this(ResourceLocation.withDefaultNamespace("textures/gui/container/" + type + ".png"),
                 ResourceLocation.withDefaultNamespace("container/" + type + "/lit_progress"),
                 ResourceLocation.withDefaultNamespace("container/" + type + "/burn_progress"));
        }
    }
    private static final Art NORMAL = new Art("furnace");
    private static final Art SMOKE = new Art("smoker");
    private static final Art BLAST = new Art("blast_furnace");

    static int pixels(int percent, int size) {
        return (Math.clamp(percent, 0, 100) * size + 99) / 100;
    }

    static void draw(GuiGraphics g, Station station, int x, int y, int power, int progress) {
        Art art = station == Station.SMOKER ? SMOKE : station == Station.BLAST ? BLAST : NORMAL;
        int h = pixels(power, 14);
        g.blit(art.background, x + 2, y + 20, 56, 36, 14, 14);
        if (h > 0) g.blitSprite(art.fire, 14, 14, 0, 14 - h, x + 2, y + 34 - h, 14, h);

        int w = pixels(progress, 24);
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x + 19F, y + 22F, 0F);
            pose.scale(2F/3F, 2F/3F, 1F);
            g.blit(art.background, 0, 0, 79, 34, 24, 16);
            if (w > 0) g.blitSprite(art.arrow, 24, 16, 0, 0, 0, 0, w, 16);
        } finally {
            pose.popPose();
        }
    }
}
