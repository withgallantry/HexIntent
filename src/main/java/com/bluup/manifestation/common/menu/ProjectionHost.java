package com.bluup.manifestation.common.menu;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public interface ProjectionHost {

    @Nullable
    ProjectedMenu projection();

    int revision();

    @Nullable
    Component projectionCaption(long gameTime);
}
