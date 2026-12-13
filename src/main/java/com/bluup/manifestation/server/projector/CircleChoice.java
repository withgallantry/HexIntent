package com.bluup.manifestation.server.projector;

import com.bluup.manifestation.common.menu.ProjectedMenu;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public record CircleChoice(UUID chooser, ProjectedMenu menu, int button, List<Integer> inputOrder) {

    private static final String TAG_CHOOSER = "chooser";
    private static final String TAG_BUTTON = "button";
    private static final String TAG_INPUTS = "inputs";

    public CircleChoice {
        inputOrder = List.copyOf(inputOrder);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(TAG_CHOOSER, chooser);
        tag.putInt(TAG_BUTTON, button);
        tag.putIntArray(TAG_INPUTS, inputOrder);
        menu.save(tag);
        return tag;
    }

    @Nullable
    public static CircleChoice load(CompoundTag tag) {
        ProjectedMenu menu = ProjectedMenu.load(tag);
        if (menu == null || !tag.hasUUID(TAG_CHOOSER)) {
            return null;
        }
        List<Integer> inputs = Arrays.stream(tag.getIntArray(TAG_INPUTS)).boxed().toList();
        return new CircleChoice(tag.getUUID(TAG_CHOOSER), menu, tag.getInt(TAG_BUTTON), inputs);
    }
}
