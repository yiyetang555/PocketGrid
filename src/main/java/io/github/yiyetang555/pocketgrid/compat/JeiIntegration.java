package io.github.yiyetang555.pocketgrid.compat;

import io.github.yiyetang555.pocketgrid.EquippedMenu;
import io.github.yiyetang555.pocketgrid.PocketGrid;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.resources.ResourceLocation;

/** Discovered by JEI only. Never include equipment in the list of crafting ingredients. */
@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return PocketGrid.id("equipped_crafting");
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(EquippedMenu.class, PocketGrid.EQUIPPED.get(),
                RecipeTypes.CRAFTING, 1, 9, 10, 36);
    }
    @Override
    public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration) {
        registration.addGenericGuiContainerHandler(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class,
            new mezz.jei.api.gui.handlers.IGuiContainerHandler<net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>>() {
                @Override public java.util.List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(
                        net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen) {
                    return io.github.yiyetang555.pocketgrid.client.ExtraPanel.areas(screen);
                }
            });
    }
}
