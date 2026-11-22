package com.bluup.manifestation.client.menu.ui;

import com.bluup.manifestation.Manifestation;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

public final class MenuShaders implements SimpleSynchronousResourceReloadListener {

    private static final ResourceLocation ID = Manifestation.id("menu_shaders");
    private static final String RECT_NAME = "manifestation_menu_rect";
    private static final String RING_NAME = "manifestation_menu_ring";
    private static final String SIGIL_NAME = "manifestation_menu_sigil";

    @Nullable
    private static ShaderInstance rect;
    @Nullable
    private static ShaderInstance ring;
    @Nullable
    private static ShaderInstance sigil;

    private MenuShaders() {
    }

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new MenuShaders());
    }

    static @Nullable ShaderInstance rect() {
        return rect;
    }

    static @Nullable ShaderInstance ring() {
        return ring;
    }

    static @Nullable ShaderInstance sigil() {
        return sigil;
    }

    @Override
    public ResourceLocation getFabricId() {
        return ID;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        rect = reload(rect, resourceManager, RECT_NAME);
        ring = reload(ring, resourceManager, RING_NAME);
        sigil = reload(sigil, resourceManager, SIGIL_NAME);
    }

    private static @Nullable ShaderInstance reload(@Nullable ShaderInstance old, ResourceManager resources, String name) {
        if (old != null) {
            old.close();
        }
        try {
            return new ShaderInstance(resources, name, DefaultVertexFormat.POSITION_TEX);
        } catch (Exception e) {
            Manifestation.LOGGER.error("Manifestation: failed to load menu shader {}; menus will use flat fills", name, e);
            return null;
        }
    }
}
